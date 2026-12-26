package swiftmatica;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.helpers.NOPLogger;
import swiftmatica.SchematicUpgrader.Outcome;

class SchematicUpgraderTest {
    @TempDir
    private Path folder;
    private Path file;
    private SchematicUpgrader upgrader;
    private final AtomicInteger tries = new AtomicInteger();

    @BeforeEach
    void setUp() throws IOException {
        file = Files.writeString(folder.resolve("build.litematic"), "one");
        upgrader = new SchematicUpgrader(FastLoadConfig.DEFAULTS, folder.resolve("state"), NOPLogger.NOP_LOGGER, () -> true);
    }

    private void check(int times, Supplier<Outcome> work) {
        for (int i = 0; i < times; i++) {
            upgrader.checkFile(folder, file, stamp -> {
                tries.incrementAndGet();
                return work.get();
            });
        }
    }

    @Test
    void aFileThatFailsWithAnErrorIsGivenUpAndNeverStopsTheScan() {
        assertDoesNotThrow(() -> check(10, () -> {
            throw new IllegalStateException("broken file");
        }));
        assertEquals(3, tries.get());
    }

    @Test
    void aFileThatBreaksTheReaderItselfIsGivenUpToo() {
        assertDoesNotThrow(() -> check(10, () -> {
            throw new StackOverflowError("nested too deep");
        }));
        assertEquals(3, tries.get());
    }

    @Test
    void aFinishedFileIsOnlyCheckedAgainAfterItChanged() throws IOException {
        check(5, () -> Outcome.DONE);
        assertEquals(1, tries.get());
        Files.writeString(file, "another size");
        check(5, () -> Outcome.DONE);
        assertEquals(2, tries.get());
    }

    @Test
    void aFileThatNeedsAWorldWaitsForOneWithoutUsingUpItsTries() {
        AtomicBoolean inWorld = new AtomicBoolean();
        upgrader = new SchematicUpgrader(FastLoadConfig.DEFAULTS, folder.resolve("state"), NOPLogger.NOP_LOGGER, inWorld::get);
        check(10, () -> inWorld.get() ? Outcome.DONE : Outcome.NEEDS_WORLD);
        assertEquals(1, tries.get());
        inWorld.set(true);
        check(10, () -> inWorld.get() ? Outcome.DONE : Outcome.NEEDS_WORLD);
        assertEquals(2, tries.get());
    }

    @Test
    void aFileThatThePlayerIsLoadingIsLeftAloneWithoutUsingUpItsTries() {
        check(10, () -> tries.get() < 6 ? Outcome.BUSY : Outcome.DONE);
        assertEquals(6, tries.get());
    }

    @Test
    void aFileGetsAnotherChanceAfterATemporaryProblem() {
        check(5, () -> tries.get() == 1 ? Outcome.RETRY_LATER : Outcome.DONE);
        assertEquals(2, tries.get());
    }
}
