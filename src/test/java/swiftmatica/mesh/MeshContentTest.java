package swiftmatica.mesh;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(15)
class MeshContentTest implements MeshQueue.Driver<String, MeshContentTest.Result> {
    private static final String COLUMN = "column";
    private static final long OPEN = Long.MAX_VALUE;
    private final List<Integer> captures = new ArrayList<>();
    private final List<Integer> visible = new ArrayList<>();
    private final List<String> callbacks = new ArrayList<>();
    private final ConcurrentLinkedQueue<String> locked = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<Throwable> errors = new ConcurrentLinkedQueue<>();
    private final AtomicInteger released = new AtomicInteger();
    private final MeshQueue<String, Result> queue = new MeshQueue<>(2, this, errors::add, () -> 100);
    private final CountDownLatch started = new CountDownLatch(1);
    private final CountDownLatch resume = new CountDownLatch(1);
    private boolean holdFirst;
    private boolean failBuild;
    private boolean failFallback;
    private boolean editDuringCapture;
    private boolean editDuringUpload;
    private boolean clearDuringUpload;
    private boolean freedWhilePublishing;
    private int revision;
    private int resorts;

    final class Result implements AutoCloseable {
        private final int snapshot;

        Result(int snapshot) {
            this.snapshot = snapshot;
        }

        public void close() {
            if (Thread.holdsLock(queue)) locked.add("close");
            released.incrementAndGet();
        }
    }

    private void callback(String name) {
        if (Thread.holdsLock(queue)) locked.add(name);
        callbacks.add(name);
    }

    @Override
    public MeshQueue.Build<Result> prepare(String key) {
        callback("prepare");
        int snapshot = revision;
        captures.add(snapshot);
        if (editDuringCapture) {
            editDuringCapture = false;
            edit();
        }
        boolean pause = holdFirst && captures.size() == 1;
        boolean fail = failBuild;
        return cancelled -> {
            if (pause) {
                started.countDown();
                resume.await();
            }
            if (fail) throw new IllegalArgumentException("build");
            return new Result(snapshot);
        };
    }

    @Override
    public Result fallback(String key) {
        callback("fallback");
        if (failFallback) throw new IllegalStateException("fallback");
        return new Result(revision);
    }

    @Override
    public void publish(String key, Result result) {
        callback("publish");
        if (clearDuringUpload) {
            queue.invalidate(key);
            freedWhilePublishing = released.get() != 0;
            return;
        }
        if (editDuringUpload) {
            editDuringUpload = false;
            edit();
        }
        visible.add(result.snapshot);
    }

    @Override
    public void failed(String key) {
        callback("failed");
    }

    private void edit() {
        revision++;
        queue.requestEdit(COLUMN);
    }

    private boolean resort() {
        resorts++;
        return true;
    }

    private void ready() throws InterruptedException {
        assertTrue(queue.awaitReady(1, 4, SECONDS));
    }

    @AfterEach
    void close() throws InterruptedException {
        queue.close();
        resume.countDown();
        assertTrue(queue.awaitTermination(4, SECONDS));
        assertTrue(locked.isEmpty(), () -> "Ran under queue monitor " + locked);
    }

    @Test
    void editingDuringEveryBuildStillPublishesEverySnapshotInOrder() throws Exception {
        edit();
        queue.pump(OPEN);
        for (int i = 1; i <= 100; i++) {
            ready();
            edit();
            assertTrue(queue.pump(OPEN));
            assertEquals(i, visible.size());
            assertEquals(i, visible.getLast());
            assertEquals(i + 1, captures.getLast());
        }
        ready();
        queue.pump(OPEN);
        assertEquals(captures, visible);
        assertEquals(101, released.get());
        assertTrue(queue.isIdle());
        assertTrue(errors.isEmpty());
    }

    @Test
    void editsWhileRunningCoalesceAndDoNotStartACompetingSnapshot() throws Exception {
        holdFirst = true;
        edit();
        queue.pump(OPEN);
        assertTrue(started.await(4, SECONDS));
        Thread placement = Thread.ofPlatform().start(() -> {
            for (int i = 0; i < 20; i++) edit();
        });
        placement.join();
        queue.request(COLUMN, true, 0);
        queue.pump(OPEN);
        assertEquals(List.of(1), captures);
        resume.countDown();
        ready();
        queue.pump(OPEN);
        assertEquals(List.of(1), visible);
        assertEquals(List.of(1, 21), captures);
        ready();
        queue.pump(OPEN);
        assertEquals(captures, visible);
        assertTrue(queue.isIdle());
    }

    @Test
    void changesDuringCaptureAndPublicationAreNotLost() throws Exception {
        edit();
        edit();
        editDuringCapture = true;
        queue.pump(OPEN);
        ready();
        queue.pump(OPEN);
        ready();
        editDuringUpload = true;
        queue.pump(OPEN);
        ready();
        queue.pump(OPEN);
        assertEquals(List.of(2, 3, 4), captures);
        assertEquals(captures, visible);
        assertTrue(queue.isIdle());
    }

    @Test
    void identityInvalidationDiscardsBothReadyResultAndPendingFollowUp() throws Exception {
        edit();
        queue.pump(OPEN);
        ready();
        edit();
        queue.invalidate(COLUMN);
        assertEquals(1, released.get());
        assertFalse(queue.pump(OPEN));
        assertTrue(queue.isIdle());
        assertTrue(visible.isEmpty());
        edit();
        queue.pump(OPEN);
        ready();
        queue.pump(OPEN);
        assertEquals(List.of(3), visible);
    }

    @Test
    void clearingWhilePublishingCannotFreeAClaimedResultOrReviveTheFollowUp() throws Exception {
        clearDuringUpload = true;
        edit();
        queue.pump(OPEN);
        ready();
        queue.changed(COLUMN);
        queue.pump(OPEN);
        assertFalse(freedWhilePublishing);
        assertEquals(1, released.get());
        assertTrue(queue.isIdle());
        assertTrue(visible.isEmpty());
        assertEquals(List.of(1), captures);
    }

    @Test
    void rendererDirtyMarkAloneSchedulesExactlyOneFollowUp() throws Exception {
        edit();
        queue.pump(OPEN);
        ready();
        revision++;
        queue.changed(COLUMN);
        queue.changed(COLUMN);
        queue.pump(OPEN);
        ready();
        queue.pump(OPEN);
        assertEquals(List.of(1, 2), visible);
        assertTrue(queue.isIdle());
    }

    @Test
    void failedFallbackStopsUntilAnActualChangeAndAllCallbacksRunUnlocked() throws Exception {
        failBuild = true;
        failFallback = true;
        edit();
        queue.pump(OPEN);
        ready();
        assertFalse(queue.pump(OPEN));
        for (int i = 0; i < 20; i++) assertFalse(queue.pump(OPEN));
        assertEquals(List.of("prepare", "fallback", "failed"), callbacks);
        assertTrue(queue.isIdle());
        assertEquals(2, errors.size());
        failFallback = false;
        edit();
        queue.pump(OPEN);
        ready();
        queue.pump(OPEN);
        assertEquals(List.of("prepare", "fallback", "failed", "prepare", "fallback", "publish"), callbacks);
        assertEquals(List.of(2), visible);
        assertEquals(1, released.get());
        assertEquals(2, errors.size());
        assertTrue(locked.isEmpty());
    }

    @Test
    void failureDoesNotEraseAnEditThatArrivedAfterCapture() throws Exception {
        failBuild = true;
        failFallback = true;
        edit();
        queue.pump(OPEN);
        ready();
        edit();
        failBuild = false;
        queue.pump(OPEN);
        ready();
        queue.pump(OPEN);
        assertEquals(List.of(1, 2), captures);
        assertEquals(List.of(2), visible);
        assertTrue(queue.isIdle());
    }

    @Test
    void lateFramesMakeOneStepAndPreferUploadOverCaptureAndResort() throws Exception {
        edit();
        queue.request("far", false, 100);
        assertFalse(queue.pump(50, this::resort));
        assertEquals(1, captures.size());
        ready();
        assertTrue(queue.pump(50, this::resort));
        assertEquals(1, visible.size());
        assertEquals(1, captures.size());
        assertFalse(queue.pump(0, this::resort));
        assertEquals(2, captures.size());
        ready();
        assertTrue(queue.pump(100, this::resort));
        assertEquals(0, resorts);
        assertFalse(queue.pump(50, this::resort));
        assertEquals(1, resorts);
    }
}
