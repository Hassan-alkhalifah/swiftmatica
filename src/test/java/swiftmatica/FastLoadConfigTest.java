package swiftmatica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class FastLoadConfigTest {

    private static Properties props(String... keyValues) {
        Properties p = new Properties();
        for (int i = 0; i < keyValues.length; i += 2) {
            p.setProperty(keyValues[i], keyValues[i + 1]);
        }
        return p;
    }

    @Test
    @DisplayName("empty file gives the defaults and no warnings")
    void parse_empty_returnsDefaults() {
        FastLoadConfig.ParseResult result = FastLoadConfig.parse(new Properties());
        assertEquals(FastLoadConfig.DEFAULTS, result.config());
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    @DisplayName("valid values are read, with spaces and any letter case")
    void parse_validValues_areUsed() {
        FastLoadConfig config = FastLoadConfig.parse(props(
                "upgradeOldSchematics", " FALSE ", "keepBackups", "false",
                "scanIntervalSeconds", "30", "renderBudgetMs", " 0", "optimizeDrawing", "False",
                "keepModels", "FALSE", "backgroundMeshing", "false", "backgroundLoading", "false")).config();
        assertEquals(new FastLoadConfig(false, false, 30, 0, false, false, false, false), config);
    }

    @Test
    @DisplayName("a bad boolean falls back to the default and is reported")
    void parse_badBoolean_warnsAndUsesDefault() {
        FastLoadConfig.ParseResult result = FastLoadConfig.parse(props("keepBackups", "yes"));
        assertTrue(result.config().keepBackups());
        assertEquals(1, result.warnings().size());
        assertTrue(result.warnings().get(0).contains("keepBackups"));
    }

    @Test
    @DisplayName("out-of-range and non-number values fall back to defaults")
    void parse_badNumbers_warnAndUseDefaults() {
        FastLoadConfig.ParseResult result = FastLoadConfig.parse(props(
                "scanIntervalSeconds", "0", "renderBudgetMs", "fast"));
        assertEquals(FastLoadConfig.DEFAULTS.scanIntervalSeconds(), result.config().scanIntervalSeconds());
        assertEquals(FastLoadConfig.DEFAULTS.renderBudgetMs(), result.config().renderBudgetMs());
        assertEquals(2, result.warnings().size());
    }

    @Test
    @DisplayName("range edges are accepted")
    void parse_rangeEdges_accepted() {
        FastLoadConfig config = FastLoadConfig.parse(props(
                "scanIntervalSeconds", "3600", "renderBudgetMs", "50")).config();
        assertEquals(3600, config.scanIntervalSeconds());
        assertEquals(50, config.renderBudgetMs());
    }

    @Test
    @DisplayName("the constructor rejects values the parser would never produce")
    void constructor_outOfRange_throws() {
        assertThrows(IllegalArgumentException.class, () -> new FastLoadConfig(true, true, 0, 4, true, true, true, true));
        assertThrows(IllegalArgumentException.class, () -> new FastLoadConfig(true, true, 5, 51, true, true, true, true));
        assertThrows(IllegalArgumentException.class, () -> new FastLoadConfig(true, true, 5, -1, true, true, true, true));
    }

    @Test
    @DisplayName("budget is converted to nanoseconds; 0 stays 0 (off)")
    void renderBudgetNanos_converts() {
        assertEquals(4_000_000L, FastLoadConfig.DEFAULTS.renderBudgetNanos());
        assertEquals(0L, new FastLoadConfig(true, true, 5, 0, true, true, true, true).renderBudgetNanos());
    }

    @Test
    @DisplayName("writing and reading the settings gives the same values")
    void toProperties_roundTrips() {
        FastLoadConfig original = new FastLoadConfig(false, true, 12, 7, true, false, true, false);
        FastLoadConfig.ParseResult result = FastLoadConfig.parse(original.toProperties());
        assertEquals(original, result.config());
        assertTrue(result.warnings().isEmpty());
    }

    @Test
    @DisplayName("warnings list cannot be changed by callers")
    void parseResult_warningsAreImmutable() {
        FastLoadConfig.ParseResult result = FastLoadConfig.parse(props("keepBackups", "maybe"));
        assertThrows(UnsupportedOperationException.class, () -> result.warnings().add("x"));
        assertFalse(result.warnings().isEmpty());
    }
}
