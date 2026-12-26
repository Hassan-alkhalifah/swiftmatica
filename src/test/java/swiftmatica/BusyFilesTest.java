package swiftmatica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class BusyFilesTest {
    private static final Path FILE = Path.of("builds", "house.litematic");

    @Test
    void theSameFileCannotBeClaimedTwiceHoweverItIsWritten() {
        assertTrue(BusyFiles.tryClaim(FILE));
        try {
            assertFalse(BusyFiles.tryClaim(Path.of("builds", "old", "..", "house.litematic").toAbsolutePath()));
            assertTrue(BusyFiles.tryClaim(Path.of("builds", "other.litematic")));
            BusyFiles.release(Path.of("builds", "other.litematic"));
        } finally {
            BusyFiles.release(FILE);
        }
        assertTrue(BusyFiles.tryClaim(FILE));
        BusyFiles.release(FILE);
    }

    @Test
    void aWaitingThreadGetsTheFileAfterwardsAndHurriesTheOwner() throws InterruptedException {
        CountDownLatch claimed = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        Thread owner = new Thread(() -> {
            BusyFiles.tryClaim(FILE);
            claimed.countDown();
            try {
                finish.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                BusyFiles.release(FILE);
            }
        });
        owner.setPriority(Thread.MIN_PRIORITY);
        owner.start();
        claimed.await();
        CountDownLatch done = new CountDownLatch(1);
        Thread waiter = new Thread(() -> {
            try {
                BusyFiles.claim(FILE);
                BusyFiles.release(FILE);
                done.countDown();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        waiter.start();
        while (owner.getPriority() != Thread.NORM_PRIORITY) {
            Thread.sleep(5);
        }
        assertEquals(1, done.getCount());
        finish.countDown();
        assertTrue(done.await(10, TimeUnit.SECONDS));
    }
}
