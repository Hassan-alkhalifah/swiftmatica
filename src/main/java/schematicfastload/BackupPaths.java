package schematicfastload;

import java.nio.file.Path;
import java.util.function.Predicate;

/** Chooses where the original copy of an upgraded schematic is kept, without overwriting older backups. */
public final class BackupPaths {

    private static final String EXTENSION = ".litematic";
    private static final int MAX_ATTEMPTS = 1000;

    private BackupPaths() {
    }

    /**
     * Mirrors the file's place under the schematics folder inside {@code backupRoot}. If that name is taken,
     * appends the old data version and then a counter.
     */
    public static Path choose(Path backupRoot, Path schematicsBase, Path file, int oldDataVersion, Predicate<Path> exists) {
        Path relative = schematicsBase.toAbsolutePath().normalize().relativize(file.toAbsolutePath().normalize());
        if (relative.startsWith("..")) {
            throw new IllegalArgumentException("File is not inside the schematics folder: " + file);
        }
        Path preferred = backupRoot.resolve(relative.toString());
        if (!exists.test(preferred)) {
            return preferred;
        }
        String name = preferred.getFileName().toString();
        String stem = name.endsWith(EXTENSION) ? name.substring(0, name.length() - EXTENSION.length()) : name;
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            String suffix = i == 0 ? "-v" + oldDataVersion : "-v" + oldDataVersion + "-" + i;
            Path candidate = preferred.resolveSibling(stem + suffix + EXTENSION);
            if (!exists.test(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("No free backup name for " + file);
    }
}
