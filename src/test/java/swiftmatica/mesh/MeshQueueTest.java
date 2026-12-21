package swiftmatica.mesh;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class MeshQueueTest {
    private static final long FOREVER = Long.MAX_VALUE;
    private final Thread owner = Thread.currentThread();
    private final List<String> prepared = new ArrayList<>();
    private final List<String> visible = new ArrayList<>();
    private final List<Throwable> errors = new ArrayList<>();
    private final AtomicInteger releases = new AtomicInteger();
    private final AtomicLong clock = new AtomicLong();

    private final class Result implements AutoCloseable {
        final String name;
        boolean closed;

        Result(String name) {
            this.name = name;
        }

        public void close() {
            assertFalse(closed);
            closed = true;
            releases.incrementAndGet();
        }
    }

    private class Driver implements MeshQueue.Driver<String, Result> {
        public MeshQueue.Build<Result> prepare(String key) {
            assertSame(owner, Thread.currentThread());
            prepared.add(key);
            return cancelled -> {
                Thread worker = Thread.currentThread();
                assertNotSame(owner, worker);
                assertTrue(worker.isDaemon());
                assertEquals(Thread.MIN_PRIORITY, worker.getPriority());
                return new Result(key);
            };
        }

        public void publish(String key, Result result) {
            assertSame(owner, Thread.currentThread());
            assertFalse(result.closed);
            visible.add(result.name);
        }

        public Result fallback(String key) {
            assertSame(owner, Thread.currentThread());
            return new Result("fallback " + key);
        }

        public void failed(String key) {
            fail(key);
        }
    }

    private MeshQueue<String, Result> queue(Driver driver) {
        return new MeshQueue<>(1, driver, errors::add, clock::get);
    }

    @Test
    void workerCountStaysSmall() {
        assertEquals(1, MeshQueue.workerCount(1));
        assertEquals(2, MeshQueue.workerCount(6));
        assertEquals(3, MeshQueue.workerCount(128));
    }

    @Test
    void promotionDistanceCapacityAndBudget() throws Exception {
        try (var queue = queue(new Driver())) {
            queue.request("far", false, 100);
            queue.request("near", false, 2);
            queue.request("edit", false, 50);
            queue.request("edit", true, 50);
            assertFalse(queue.pump(FOREVER));
            assertTrue(queue.awaitReady(2, 4, SECONDS));
            assertEquals(List.of("edit", "near"), prepared);
            clock.set(10);
            assertTrue(queue.pump(10));
            assertEquals(List.of("edit"), visible);
            queue.pump(FOREVER);
            if (!queue.isIdle()) {
                assertTrue(queue.awaitReady(1, 4, SECONDS));
                queue.pump(FOREVER);
            }
            assertEquals(List.of("edit", "near", "far"), visible);
            assertTrue(queue.isIdle());
            assertEquals(3, releases.get());
            assertTrue(errors.isEmpty());
        }
    }

    @Test
    void identityChangeDuringBuildPublishesOnlyTheReplacement() throws Exception {
        var started = new CountDownLatch(1);
        var proceed = new CountDownLatch(1);
        var calls = new AtomicInteger();
        var driver = new Driver() {
            public MeshQueue.Build<Result> prepare(String key) {
                int revision = calls.incrementAndGet();
                return cancelled -> {
                    if (revision == 1) {
                        started.countDown();
                        proceed.await();
                        assertTrue(cancelled.getAsBoolean());
                    }
                    return new Result(key + revision);
                };
            }
        };
        try (var queue = queue(driver)) {
            queue.request("x", false, 2);
            queue.pump(FOREVER);
            assertTrue(started.await(4, SECONDS));
            queue.invalidate("x");
            queue.request("x", true, 1);
            queue.pump(FOREVER);
            proceed.countDown();
            assertTrue(queue.awaitReady(1, 4, SECONDS));
            queue.pump(FOREVER);
            assertEquals(List.of("x2"), visible);
            assertEquals(2, releases.get());
            assertTrue(queue.isIdle());
        } finally {
            proceed.countDown();
        }
    }

    @Test
    void oldWorkerCanFinishAfterItsReplacementWasPublished() throws Exception {
        var started = new CountDownLatch(1);
        var proceed = new CountDownLatch(1);
        var driver = new Driver() {
            int revision;

            public MeshQueue.Build<Result> prepare(String key) {
                int version = ++revision;
                return cancelled -> {
                    if (version == 1) {
                        started.countDown();
                        proceed.await();
                    }
                    return new Result(key + version);
                };
            }
        };
        var queue = new MeshQueue<>(2, driver, errors::add, clock::get);
        try (queue) {
            queue.request("column", false, 1);
            queue.pump(FOREVER);
            assertTrue(started.await(4, SECONDS));
            queue.invalidate("column");
            queue.request("column", true, 1);
            queue.pump(FOREVER);
            assertTrue(queue.awaitReady(1, 4, SECONDS));
            assertTrue(queue.pump(FOREVER));
            assertEquals(List.of("column2"), visible);
            assertEquals(1, releases.get());
            assertFalse(queue.isIdle());
        } finally {
            proceed.countDown();
        }
        assertTrue(queue.awaitTermination(4, SECONDS));
        assertEquals(2, releases.get());
        assertTrue(queue.isIdle());
        assertTrue(errors.isEmpty());
    }

    @Test
    void checksDeadlineBetweenSnapshotsAndBetweenUploads() throws Exception {
        try (var queue = queue(new Driver() {
            public MeshQueue.Build<Result> prepare(String key) {
                clock.incrementAndGet();
                return super.prepare(key);
            }

            public void publish(String key, Result result) {
                clock.incrementAndGet();
                super.publish(key, result);
            }
        })) {
            queue.request("first", false, 1);
            queue.request("next", false, 2);
            assertFalse(queue.pump(1));
            assertEquals(List.of("first"), prepared);
            assertTrue(queue.awaitReady(1, 4, SECONDS));
            assertTrue(queue.pump(2));
            assertEquals(List.of("first"), prepared);
            queue.request("other", false, 3);
            assertFalse(queue.pump(4));
            assertTrue(queue.awaitReady(2, 4, SECONDS));
            queue.request("other", true, 3);
            assertTrue(queue.pump(5));
            assertEquals(List.of("first", "other"), visible);
            assertTrue(queue.pump(6));
            assertEquals(List.of("first", "other", "next"), visible);
            assertTrue(queue.isIdle());
        }
    }

    @Test
    void captureFailureAndBrokenRetryDoNotPublishOrBlockTheNextColumn() throws Exception {
        List<String> retried = new ArrayList<>();
        try (var queue = queue(new Driver() {
            public MeshQueue.Build<Result> prepare(String key) {
                if (key.equals("bad")) throw new UnsupportedOperationException("capture");
                return super.prepare(key);
            }

            public Result fallback(String key) {
                assertSame(owner, Thread.currentThread());
                throw new IllegalArgumentException("fallback");
            }

            public void failed(String key) {
                retried.add(key);
            }
        })) {
            queue.request("bad", true, 1);
            queue.request("ok", false, 2);
            queue.pump(FOREVER);
            assertTrue(queue.awaitReady(2, 4, SECONDS));
            queue.pump(FOREVER);
            assertEquals(List.of("ok"), visible);
            assertEquals(List.of("bad"), retried);
            assertEquals(2, errors.size());
            assertTrue(queue.isIdle());
        }
    }

    @Test
    void invalidateReadyAndClearWaitingThenReuse() throws Exception {
        try (var queue = queue(new Driver())) {
            queue.request("moved", false, 0);
            queue.request("cleared", false, 1);
            queue.request("waiting", false, 2);
            queue.pump(FOREVER);
            assertTrue(queue.awaitReady(2, 4, SECONDS));
            queue.invalidate("moved");
            assertEquals(1, releases.get());
            queue.clear();
            assertEquals(2, releases.get());
            assertTrue(queue.isIdle());
            queue.request("new", false, 0);
            queue.pump(0);
            assertTrue(queue.awaitReady(1, 4, SECONDS));
            queue.pump(FOREVER);
            assertEquals(List.of("new"), visible);
        }
    }

    @Test
    void staleFailureIsDroppedAndCurrentFailuresRetryOnceEachOnOwner() throws Exception {
        try (var queue = queue(new Driver() {
            public MeshQueue.Build<Result> prepare(String key) {
                return cancelled -> { throw new IllegalStateException("bad model " + key); };
            }
        })) {
            for (String key : List.of("obsolete", "a", "b")) {
                queue.request(key, false, 0);
                queue.pump(0);
                assertTrue(queue.awaitReady(1, 4, SECONDS));
                if (key.equals("obsolete")) queue.invalidate(key);
                queue.pump(FOREVER);
            }
            assertEquals(List.of("fallback a", "fallback b"), visible);
            assertEquals(1, errors.size());
            assertEquals(2, releases.get());
        }
    }

    @Test
    void failedUploadClosesResultAndSignalsFailure() throws Exception {
        List<String> retry = new ArrayList<>();
        try (var queue = queue(new Driver() {
            public void publish(String key, Result result) {
                throw new IllegalStateException("upload");
            }

            public void failed(String key) {
                retry.add(key);
            }
        })) {
            queue.request("x", false, 1);
            queue.pump(0);
            assertTrue(queue.awaitReady(1, 4, SECONDS));
            assertFalse(queue.pump(FOREVER));
            assertEquals(List.of("x"), retry);
            assertEquals(1, releases.get());
            assertEquals(1, errors.size());
        }
    }

    @Test
    void externalInvalidationDisposesReadyResultWithoutAnotherFrame() throws Exception {
        try (var queue = queue(new Driver())) {
            queue.request("removed", false, 0);
            queue.pump(FOREVER);
            assertTrue(queue.awaitReady(1, 4, SECONDS));
            Thread placement = Thread.ofPlatform().start(() -> queue.invalidate("removed"));
            placement.join();
            assertTrue(queue.isIdle());
            assertEquals(1, releases.get());
            assertTrue(visible.isEmpty());
        }
    }

    @Test
    void closeWhileRunningNeedsNoLaterFrame() throws Exception {
        var started = new CountDownLatch(1);
        var proceed = new CountDownLatch(1);
        var queue = queue(new Driver() {
            public MeshQueue.Build<Result> prepare(String key) {
                return cancelled -> {
                    started.countDown();
                    proceed.await();
                    return new Result(key);
                };
            }
        });
        try {
            queue.request("active", false, 1);
            queue.request("submitted", false, 2);
            queue.request("waiting", false, 3);
            queue.pump(FOREVER);
            assertTrue(started.await(4, SECONDS));
        } finally {
            queue.close();
            proceed.countDown();
        }
        assertTrue(queue.awaitTermination(4, SECONDS));
        assertEquals(1, releases.get());
        queue.request("late", true, 1);
        assertFalse(queue.pump(FOREVER));
        assertTrue(queue.isIdle());
        assertTrue(visible.isEmpty());
    }
}
