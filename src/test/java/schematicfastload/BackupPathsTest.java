package schematicfastload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BackupPathsTest {

    private static final Path BASE = Path.of("C:/game/schematics");
    private static final Path BACKUPS = Path.of("C:/game/config/schematicfastload/backups");

    @Test
    @DisplayName("a free name mirrors the file's place under the schematics folder")
    void choose_free_mirrorsRelativePath() {
        Path file = BASE.resolve("farms/Autostorage.litematic");
        Path chosen = BackupPaths.choose(BACKUPS, BASE, file, 4903, p -> false);
        assertEquals(BACKUPS.resolve("farms/Autostorage.litematic"), chosen);
    }

    @Test
    @DisplayName("an existing backup is never overwritten: the old data version is added")
    void choose_taken_addsVersion() {
        Path file = BASE.resolve("Autostorage.litematic");
        Set<Path> taken = Set.of(BACKUPS.resolve("Autostorage.litematic"));
        Path chosen = BackupPaths.choose(BACKUPS, BASE, file, 4903, taken::contains);
        assertEquals(BACKUPS.resolve("Autostorage-v4903.litematic"), chosen);
    }

    @Test
    @DisplayName("when the versioned name is also taken a counter is added")
    void choose_versionTaken_addsCounter() {
        Path file = BASE.resolve("Autostorage.litematic");
        Set<Path> taken = Set.of(BACKUPS.resolve("Autostorage.litematic"), BACKUPS.resolve("Autostorage-v4903.litematic"));
        Path chosen = BackupPaths.choose(BACKUPS, BASE, file, 4903, taken::contains);
        assertEquals(BACKUPS.resolve("Autostorage-v4903-1.litematic"), chosen);
    }

    @Test
    @DisplayName("a file outside the schematics folder is refused")
    void choose_outsideBase_throws() {
        Path file = Path.of("C:/elsewhere/x.litematic");
        assertThrows(IllegalArgumentException.class, () -> BackupPaths.choose(BACKUPS, BASE, file, 4903, p -> false));
    }

    @Test
    @DisplayName("gives up instead of looping forever when every name is taken")
    void choose_allTaken_throws() {
        Path file = BASE.resolve("a.litematic");
        assertThrows(IllegalStateException.class, () -> BackupPaths.choose(BACKUPS, BASE, file, 1, p -> true));
    }
}
