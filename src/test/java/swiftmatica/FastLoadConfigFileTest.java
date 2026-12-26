package swiftmatica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.helpers.NOPLogger;

class FastLoadConfigFileTest {

    private static final Logger LOG = NOPLogger.NOP_LOGGER;

    @TempDir
    Path dir;

    @Test
    @DisplayName("first start writes a commented file that reads back as the defaults")
    void loadOrCreate_missingFile_createsDefaults() throws IOException {
        Path file = dir.resolve("config").resolve("swiftmatica.properties");
        assertEquals(FastLoadConfig.DEFAULTS, FastLoadConfigFile.loadOrCreate(file, LOG));
        String text = Files.readString(file);
        for (Object key : FastLoadConfig.DEFAULTS.toProperties().keySet()) {
            assertTrue(text.contains(key + "="), "value missing for " + key);
            assertTrue(text.contains("#" + key + ":"), "explanation missing for " + key);
        }
        assertEquals(FastLoadConfig.DEFAULTS, FastLoadConfigFile.loadOrCreate(file, LOG));
    }

    @Test
    @DisplayName("the player's values are used and their file is left alone")
    void loadOrCreate_existingFile_isReadNotRewritten() throws IOException {
        Path file = dir.resolve("settings.properties");
        String mine = "renderBudgetMs=8\noptimizeDrawing=false\nkeepModels=false\nbackgroundMeshing=false\nbackgroundLoading=false\n";
        Files.writeString(file, mine);
        assertEquals(new FastLoadConfig(true, true, 5, 8, false, false, false, false), FastLoadConfigFile.loadOrCreate(file, LOG));
        assertEquals(mine, Files.readString(file));
    }

    @Test
    @DisplayName("a damaged file gives the defaults instead of stopping the game")
    void loadOrCreate_damagedFile_usesDefaults() throws IOException {
        Path file = dir.resolve("settings.properties");
        Files.writeString(file, "renderBudgetMs=\\u12");
        assertEquals(FastLoadConfig.DEFAULTS, FastLoadConfigFile.loadOrCreate(file, LOG));
    }
}
