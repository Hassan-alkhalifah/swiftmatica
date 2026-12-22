package swiftmatica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class UpgradeDecisionTest {

    private static final int GAME = 5023;
    private static final int FORMAT = 7;

    @ParameterizedTest(name = "version {0}, data version {1} -> {2}")
    @CsvSource({
        "7, 4903, UPGRADE",          // the user's Autostorage file: saved on an older 26.x
        "6, 3700, UPGRADE",          // 1.20.4 schematic, older format too
        "7, 5023, ALREADY_CURRENT",
        "6, 5023, UPGRADE",          // current data version but old format still converts on load
        "7, 5100, NEWER_THAN_GAME",
        "7, -1, UNSUPPORTED",        // no data version: Litematica would have to guess
        "7, 0, UNSUPPORTED",
        "0, 4903, UNSUPPORTED",
        "8, 4903, UNSUPPORTED",      // format newer than this Litematica writes
        "1, 1139, UPGRADE",
    })
    @DisplayName("decide")
    void decide(int version, int dataVersion, UpgradeDecision expected) {
        assertEquals(expected, UpgradeDecision.decide(version, dataVersion, GAME, FORMAT, false));
    }

    @ParameterizedTest(name = "data version {0} -> {1}")
    @CsvSource({
        "3441, NEEDS_NEWER_LITEMATICA",   // before 1.20 the blocks need corrections that the older Litematica gets wrong
        "2566, NEEDS_NEWER_LITEMATICA",
        "3442, UPGRADE",
        "4903, UPGRADE",
        "5023, ALREADY_CURRENT",
        "5100, NEWER_THAN_GAME",
        "0, UNSUPPORTED",
    })
    @DisplayName("a Litematica that ignores the file's version only gets files from 1.20 on")
    void decide_oldFixers(int dataVersion, UpgradeDecision expected) {
        assertEquals(expected, UpgradeDecision.decide(FORMAT, dataVersion, GAME, FORMAT, true));
    }

    @Test
    @DisplayName("only files from before Minecraft 1.16 wait for a world")
    void needsWorld_before1_16() {
        assertTrue(UpgradeDecision.needsWorld(2565));
        assertFalse(UpgradeDecision.needsWorld(2566));
    }
}
