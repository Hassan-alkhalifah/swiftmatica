package swiftmatica.mesh;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** The owner pumps work. Requests, changes, completion and invalidation may arrive on other threads. */
public final class MeshQueue<K, R extends AutoCloseable> implements AutoCloseable {
    // Lock order is FastMeshing.CHANGES then this monitor. Never call a driver or close a result under this monitor.
    public interface Driver<K, R> {
        Build<R> prepare(K key);
        R fallback(K key);
        void publish(K key, R result);
        void failed(K key);
    }

    @FunctionalInterface
    public interface Build<R> {
        R run(BooleanSupplier cancelled) throws Exception;
    }

    private record Cause(Class<?> type, StackTraceElement site) {
        static Cause of(Throwable error) {
            for (int i = 0; i < 32 && error.getCause() != null; i++) {
                error = error.getCause();
            }
            var trace = error.getStackTrace();
            return new Cause(error.getClass(), trace.length == 0 ? null : trace[0]);
        }
    }

    private final class Job {
        final K key;
        final long order = sequence++;
        boolean urgent;
        double distance;
        boolean started;
        boolean again;
        volatile boolean cancelled;
        R result;
        Throwable failure;

        Job(K key, boolean urgent, double distance) {
            this.key = key;
            this.urgent = urgent;
            this.distance = distance;
        }
    }

    private final Comparator<Job> priority = Comparator.comparing((Job j) -> !j.urgent)
            .thenComparingDouble(j -> j.distance).thenComparingLong(j -> j.order);
    private final PriorityQueue<Job> waiting = new PriorityQueue<>(priority);
    private final PriorityQueue<Job> ready = new PriorityQueue<>(priority);
    private final Map<K, Job> current = new IdentityHashMap<>();
    private final Set<Cause> logged = new HashSet<>();
    private final Driver<K, R> driver;
    private final Consumer<Throwable> log;
    private final ExecutorService pool;
    private final LongSupplier clock;
    private final int capacity;
    private int occupied;
    private long sequence;
    private boolean closed;

    public static int workerCount(int cpus) {
        return Math.clamp(cpus / 3, 1, 3);
    }

    public MeshQueue(int threads, Driver<K, R> driver, Consumer<Throwable> log) {
        this(threads, driver, log, System::nanoTime);
    }

    MeshQueue(int threads, Driver<K, R> driver, Consumer<Throwable> log, LongSupplier clock) {
        this.driver = driver;
        this.log = log;
        this.clock = clock;
        capacity = threads + 1;
        pool = Executors.newFixedThreadPool(threads, Thread.ofPlatform()
                .name("Swiftmatica-Mesh-", 1).daemon(true).priority(Thread.MIN_PRIORITY)
                .inheritInheritableThreadLocals(false).factory());
    }

    public synchronized void request(K key, boolean urgent, double distance) {
        if (closed) return;
        Job job = current.get(key);
        if (job == null) {
            job = new Job(key, urgent, distance);
            current.put(key, job);
            waiting.add(job);
        } else if ((urgent && !job.urgent) || distance < job.distance) {
            boolean pending = waiting.remove(job);
            boolean complete = ready.remove(job);
            job.urgent |= urgent;
            job.distance = Math.min(job.distance, distance);
            if (pending) waiting.add(job);
            if (complete) ready.add(job);
        }
    }

    /** A waiting snapshot already covers this edit. Keep a started one publishable and coalesce its successor. */
    public synchronized void changed(K key) {
        Job job = current.get(key);
        if (job != null && job.started) job.again = true;
    }

    /** A direct block write may have no subsequent renderer notification. */
    public synchronized void requestEdit(K key) {
        changed(key);
        request(key, true, 0);
    }

    public void invalidate(K key) {
        R discard = null;
        synchronized (this) {
            Job job = current.remove(key);
            if (job == null) return;
            job.cancelled = true;
            waiting.remove(job);
            if (ready.remove(job)) {
                occupied--;
                discard = job.result;
            }
        }
        // Running and already claimed results still belong to the worker or publisher.
        release(discard);
    }

    public synchronized boolean isIdle() {
        return current.isEmpty() && occupied == 0;
    }

    public synchronized List<K> keys() {
        return new ArrayList<>(current.keySet());
    }

    public boolean pump(long deadline) {
        return pump(deadline, () -> false);
    }

    /** Like Litematica, try one operation even on late frames. Zero permits only that operation. */
    public boolean pump(long deadline, BooleanSupplier resort) {
        boolean uploaded = false;
        int available;
        synchronized (this) {
            available = ready.size();
        }
        do {
            Job job = null;
            boolean complete;
            synchronized (this) {
                if (closed) break;
                complete = available > 0 && !ready.isEmpty();
                if (complete) {
                    available--;
                    job = ready.remove();
                    occupied--;
                } else if (occupied < capacity && !waiting.isEmpty()) {
                    job = waiting.remove();
                    job.started = true;
                    occupied++;
                }
            }
            if (job == null) {
                if (!resort.getAsBoolean()) break;
            } else if (complete) uploaded |= publish(job);
            else start(job);
        } while (deadline != 0 && clock.getAsLong() < deadline);
        return uploaded;
    }

    private void start(Job job) {
        try {
            Build<R> build = driver.prepare(job.key);
            if (build == null) {
                finish(job, null, null);
            } else {
                pool.execute(() -> run(job, build));
            }
        } catch (Throwable error) {
            finish(job, null, error);
        }
    }

    private void run(Job job, Build<R> build) {
        R result;
        try {
            result = job.cancelled ? null : build.run(() -> job.cancelled);
        } catch (Throwable error) {
            finish(job, null, error);
            return;
        }
        finish(job, result, null);
    }

    private void finish(Job job, R result, Throwable failure) {
        synchronized (this) {
            if (!job.cancelled) {
                job.result = result;
                job.failure = failure;
                ready.add(job);
                notifyAll();
                return;
            }
            occupied--;
        }
        release(result);
    }

    private boolean publish(Job job) {
        R result = job.result;
        try {
            if (job.cancelled) return false;
            if (job.failure != null) {
                report(job.failure);
                result = driver.fallback(job.key);
            }
            if (result == null || job.cancelled) return false;
            driver.publish(job.key, result);
            return true;
        } catch (Throwable error) {
            report(error);
            driver.failed(job.key);
            return false;
        } finally {
            // Keep the key registered through staging, including edits made by the callbacks themselves.
            synchronized (this) {
                if (current.remove(job.key, job) && job.again && !closed) request(job.key, true, job.distance);
            }
            release(result);
        }
    }

    private void release(R result) {
        if (result == null) return;
        try {
            result.close();
        } catch (Exception error) {
            report(error);
        }
    }

    public void report(Throwable error) {
        synchronized (this) {
            if (!logged.add(Cause.of(error))) return;
        }
        log.accept(error);
    }

    public void clear() {
        for (K key : keys()) invalidate(key);
    }

    @Override
    public void close() {
        synchronized (this) {
            closed = true;
        }
        clear();
        // Cancelled jobs still run their disposal path. Never interrupt a native write or wait on the render thread.
        pool.shutdown();
    }

    synchronized boolean awaitReady(int count, long timeout, TimeUnit unit) throws InterruptedException {
        long deadline = System.nanoTime() + unit.toNanos(timeout);
        while (ready.size() < count) {
            long left = deadline - System.nanoTime();
            if (left <= 0) return false;
            TimeUnit.NANOSECONDS.timedWait(this, left);
        }
        return true;
    }

    boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        return pool.awaitTermination(timeout, unit);
    }
}
