package swiftmatica;

import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.util.DataFixerMode;
import fi.dy.masa.litematica.util.FileType;
import fi.dy.masa.malilib.util.data.tag.CompoundData;
import fi.dy.masa.malilib.util.data.tag.util.DataFileUtils;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.slf4j.Logger;

/**
 * Background worker that rewrites old-version .litematic files in the current data version, once each,
 * so Litematica no longer runs the vanilla data fixer on the render thread every time they are loaded.
 */
final class SchematicUpgrader implements Runnable {

    static final int SCHEMATIC_FORMAT_VERSION = 7;
    private static final String EXTENSION = ".litematic";
    private static final int MAX_FOLDER_DEPTH = 16;
    private static final int MAX_FAILURES_PER_FILE = 3;

    private final FastLoadConfig config;
    private final Path backupRoot;
    private final Path workDir;
    private final Logger log;
    private final BooleanSupplier inWorld;
    private volatile boolean running = true;
    private boolean warnedAboutFixerMode = false;

    // Confined to the worker thread: files already handled at this size/time, and failure counts.
    private final Map<Path, FileStamp> handled = new HashMap<>();
    private final Map<Path, Integer> failures = new HashMap<>();
    private final Map<Path, FileStamp> waitingForWorld = new HashMap<>();

    SchematicUpgrader(FastLoadConfig config, Path stateDir, Logger log, BooleanSupplier inWorld) {
        this.config = config;
        this.backupRoot = stateDir.resolve("backups");
        this.workDir = stateDir.resolve("tmp");
        this.log = log;
        this.inWorld = inWorld;
    }

    void stop() {
        running = false;
    }

    @Override
    public void run() {
        clearLeftoverTempFiles();
        sleepSeconds(config.scanIntervalSeconds());
        while (running) {
            try {
                scanOnce();
            } catch (RuntimeException e) {
                log.error("Schematic scan failed; will try again later", e);
            }
            sleepSeconds(config.scanIntervalSeconds());
        }
    }

    private void scanOnce() {
        if (!fixerModeAllowsUpgrade()) {
            return;
        }
        Path base = DataManager.getSchematicsBaseDirectory();
        if (base == null || !Files.isDirectory(base)) {
            return;
        }
        for (Path file : listSchematics(base)) {
            if (!running) {
                return;
            }
            checkFile(base, file, stamp -> process(base, file, stamp));
        }
    }

    // With any other mode the fixer is partly skipped; stamping the file as current would hide that forever.
    private boolean fixerModeAllowsUpgrade() {
        boolean always = Configs.Generic.DATAFIXER_MODE.getOptionListValue() == DataFixerMode.ALWAYS;
        if (!always && !warnedAboutFixerMode) {
            log.warn("Litematica datafixerMode is not 'always'; old schematics will not be upgraded");
            warnedAboutFixerMode = true;
        }
        return always;
    }

    private List<Path> listSchematics(Path base) {
        try (Stream<Path> paths = Files.walk(base, MAX_FOLDER_DEPTH)) {
            return paths.filter(p -> p.getFileName().toString().toLowerCase().endsWith(EXTENSION))
                    .filter(Files::isRegularFile)
                    .toList();
        } catch (IOException | RuntimeException e) {
            log.warn("Could not list schematics in {}: {}", base, e.toString());
            return List.of();
        }
    }

    void checkFile(Path base, Path file, Function<FileStamp, Outcome> work) {
        FileStamp stamp;
        try {
            stamp = FileStamp.of(file);
        } catch (IOException e) {
            return;
        }
        if (stamp.equals(handled.get(file))) {
            return;
        }
        if (stamp.equals(waitingForWorld.get(file)) && !inWorld.getAsBoolean()) {
            return;
        }
        waitingForWorld.remove(file);
        Outcome outcome = attempt(base, file, () -> work.apply(stamp));
        if (outcome == Outcome.NEEDS_WORLD) {
            waitingForWorld.put(file, stamp);
            return;
        }
        if (outcome == Outcome.BUSY) {
            return;
        }
        if (outcome == Outcome.RETRY_LATER && failures.merge(file, 1, Integer::sum) < MAX_FAILURES_PER_FILE) {
            return;
        }
        failures.remove(file);
        try {
            handled.put(file, FileStamp.of(file));
        } catch (IOException e) {
            handled.put(file, stamp);
        }
    }

    /** One broken file must not keep the files after it from being upgraded. */
    private Outcome attempt(Path base, Path file, Supplier<Outcome> work) {
        try {
            return work.get();
        } catch (RuntimeException | StackOverflowError | LinkageError | AssertionError e) {
            log.warn("Could not upgrade {}", base.relativize(file), e);
            return Outcome.RETRY_LATER;
        }
    }

    enum Outcome { DONE, RETRY_LATER, NEEDS_WORLD, BUSY }

    private Outcome process(Path base, Path file, FileStamp stamp) {
        CompoundData original = DataFileUtils.readCompoundDataFromNbtFile(file);
        if (original == null) {
            log.warn("Skipping {}: not a readable schematic", base.relativize(file));
            return Outcome.DONE;
        }
        int version = original.getIntOrDefault(SchematicIntegrity.TAG_VERSION, -1);
        int dataVersion = original.getIntOrDefault(SchematicIntegrity.TAG_DATA_VERSION, -1);
        int gameVersion = LitematicaSchematic.MINECRAFT_DATA_VERSION;
        UpgradeDecision decision = UpgradeDecision.decide(version, dataVersion, gameVersion, SCHEMATIC_FORMAT_VERSION,
                LitematicaFixers.IGNORE_FILE_VERSION);
        if (decision == UpgradeDecision.NEEDS_NEWER_LITEMATICA) {
            log.warn("Not upgrading {}: it is from before Minecraft 1.20, and this Litematica makes mistakes with such files. "
                    + "Litematica 0.29.2 or newer can upgrade it", base.relativize(file));
        }
        if (decision != UpgradeDecision.UPGRADE) {
            return Outcome.DONE;
        }
        if (UpgradeDecision.needsWorld(dataVersion) && !inWorld.getAsBoolean()) {
            return Outcome.NEEDS_WORLD;
        }
        // The player is loading this file right now. Two threads converting it would only slow each other down.
        if (!BusyFiles.tryClaim(file)) {
            return Outcome.BUSY;
        }
        try {
            return upgrade(base, file, stamp, original, dataVersion);
        } finally {
            BusyFiles.release(file);
            Thread.currentThread().setPriority(Thread.MIN_PRIORITY);
        }
    }

    private Outcome upgrade(Path base, Path file, FileStamp stamp, CompoundData original, int oldDataVersion) {
        long start = System.nanoTime();
        LitematicaSchematic schematic = LitematicaSchematic.createFromFile(file.getParent(), file.getFileName().toString(), FileType.LITEMATICA_SCHEMATIC);
        if (schematic == null) {
            log.warn("Skipping {}: Litematica could not load it", base.relativize(file));
            return Outcome.DONE;
        }
        CompoundData upgraded = schematic.writeToData();
        Optional<String> problem = SchematicIntegrity.problem(original, upgraded, LitematicaSchematic.MINECRAFT_DATA_VERSION, SCHEMATIC_FORMAT_VERSION);
        if (problem.isPresent()) {
            log.warn("Not upgrading {}: {}; the original file is kept as it is", base.relativize(file), problem.get());
            return Outcome.DONE;
        }
        return replaceFile(base, file, stamp, upgraded, oldDataVersion, start);
    }

    private Outcome replaceFile(Path base, Path file, FileStamp stamp, CompoundData upgraded, int oldDataVersion, long start) {
        Path temp = workDir.resolve(UUID.randomUUID() + EXTENSION);
        try {
            Files.createDirectories(workDir);
            if (!DataFileUtils.writeCompoundDataToCompressedNbtFile(temp, upgraded) || !readsBack(temp)) {
                log.warn("Could not write a valid upgraded copy of {}", base.relativize(file));
                return Outcome.RETRY_LATER;
            }
            if (!stamp.equals(FileStamp.of(file))) {
                log.info("{} changed while it was being upgraded; checking it again later", base.relativize(file));
                return Outcome.RETRY_LATER;
            }
            Optional<Path> backup = config.keepBackups() ? Optional.of(backUp(base, file, oldDataVersion)) : Optional.empty();
            try {
                if (!stamp.equals(FileStamp.of(file))) {
                    throw new IOException("the file was saved again during the backup");
                }
                moveIntoPlace(temp, file);
            } catch (IOException e) {
                backup.ifPresent(this::deleteQuietly);
                throw e;
            }
            long ms = (System.nanoTime() - start) / 1_000_000L;
            log.info("Upgraded {} from data version {} to {} in {} ms{}", base.relativize(file), oldDataVersion,
                    LitematicaSchematic.MINECRAFT_DATA_VERSION, ms, backup.map(b -> " (original saved to " + b + ")").orElse(""));
            return Outcome.DONE;
        } catch (IOException | RuntimeException e) {
            log.warn("Could not replace {} with its upgraded copy: {}", base.relativize(file), e.toString());
            return Outcome.RETRY_LATER;
        } finally {
            deleteQuietly(temp);
        }
    }

    private boolean readsBack(Path temp) {
        CompoundData check = DataFileUtils.readCompoundDataFromNbtFile(temp);
        return check != null && check.getIntOrDefault(SchematicIntegrity.TAG_DATA_VERSION, -1) == LitematicaSchematic.MINECRAFT_DATA_VERSION;
    }

    private Path backUp(Path base, Path file, int oldDataVersion) throws IOException {
        Path target = BackupPaths.choose(backupRoot, base, file, oldDataVersion, Files::exists);
        Files.createDirectories(target.getParent());
        Files.copy(file, target, StandardCopyOption.COPY_ATTRIBUTES);
        return target;
    }

    // Atomic so Litematica never reads a half-written file; falls back when the folders are on different drives.
    private static void moveIntoPlace(Path temp, Path file) throws IOException {
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    // A game closed mid-write leaves temp files behind; they are never the user's data.
    private void clearLeftoverTempFiles() {
        if (!Files.isDirectory(workDir)) {
            return;
        }
        try (Stream<Path> leftovers = Files.list(workDir)) {
            leftovers.filter(p -> p.getFileName().toString().endsWith(EXTENSION)).forEach(this::deleteQuietly);
        } catch (IOException e) {
            log.debug("Could not clear {}", workDir, e);
        }
    }

    private void deleteQuietly(Path temp) {
        try {
            Files.deleteIfExists(temp);
        } catch (IOException e) {
            log.debug("Could not delete temp file {}", temp, e);
        }
    }

    private void sleepSeconds(int seconds) {
        try {
            Thread.sleep(seconds * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            running = false;
        }
    }
}
