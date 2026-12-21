package schematicfastload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fi.dy.masa.malilib.util.data.tag.CompoundData;
import fi.dy.masa.malilib.util.data.tag.ListData;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SchematicIntegrityTest {

    private static final int GAME = 5023;
    private static final int FORMAT = 7;

    private static ListData listOf(int count) {
        ListData list = new ListData();
        for (int i = 0; i < count; i++) {
            list.add(new CompoundData().putInt("i", i));
        }
        return list;
    }

    private static CompoundData region(int stateLongs, int tileEntities, int entities, int sizeX) {
        CompoundData size = new CompoundData().putInt("x", sizeX).putInt("y", 106).putInt("z", 196);
        return new CompoundData()
                .putLongArray("BlockStates", new long[stateLongs])
                .put("BlockStatePalette", listOf(3))
                .put("Size", size)
                .put("TileEntities", listOf(tileEntities))
                .put("Entities", listOf(entities));
    }

    private static CompoundData schematic(int dataVersion, CompoundData... regions) {
        CompoundData wrapper = new CompoundData();
        for (int i = 0; i < regions.length; i++) {
            wrapper.put("Region " + i, regions[i]);
        }
        return new CompoundData().putInt("MinecraftDataVersion", dataVersion).putInt("Version", FORMAT).put("Regions", wrapper);
    }

    private static Optional<String> check(CompoundData before, CompoundData after) {
        return SchematicIntegrity.problem(before, after, GAME, FORMAT);
    }

    @Test
    @DisplayName("same shape, new data version: safe to write")
    void problem_matching_isEmpty() {
        assertEquals(Optional.empty(), check(schematic(4903, region(64, 10, 2, 204)), schematic(GAME, region(64, 10, 2, 204))));
    }

    @Test
    @DisplayName("upgraded copy with the wrong data version is refused")
    void problem_wrongDataVersion() {
        assertTrue(check(schematic(4903, region(64, 1, 1, 4)), schematic(4903, region(64, 1, 1, 4))).isPresent());
    }

    @Test
    @DisplayName("upgraded copy with the wrong format version is refused")
    void problem_wrongFormatVersion() {
        CompoundData after = schematic(GAME, region(64, 1, 1, 4)).putInt("Version", 6);
        assertTrue(check(schematic(4903, region(64, 1, 1, 4)), after).orElseThrow().contains("schematic version"));
    }

    @Test
    @DisplayName("a missing region is refused")
    void problem_regionMissing() {
        CompoundData before = schematic(4903, region(64, 1, 1, 4), region(8, 0, 0, 2));
        CompoundData after = schematic(GAME, region(64, 1, 1, 4));
        assertTrue(check(before, after).orElseThrow().contains("region names"));
    }

    @Test
    @DisplayName("an original with no regions is refused")
    void problem_noRegions() {
        assertTrue(check(schematic(4903), schematic(GAME)).orElseThrow().contains("no regions"));
    }

    @Test
    @DisplayName("changed block data length is refused")
    void problem_blockDataLength() {
        assertTrue(check(schematic(4903, region(64, 1, 1, 4)), schematic(GAME, region(63, 1, 1, 4))).orElseThrow().contains("block data length"));
    }

    @Test
    @DisplayName("empty block data is refused")
    void problem_blockDataLost() {
        assertTrue(check(schematic(4903, region(64, 1, 1, 4)), schematic(GAME, region(0, 1, 1, 4))).orElseThrow().contains("lost its block data"));
    }

    @Test
    @DisplayName("a lost block entity (chest contents) is refused")
    void problem_tileEntityLost() {
        assertTrue(check(schematic(4903, region(64, 10159, 773, 4)), schematic(GAME, region(64, 10158, 773, 4))).orElseThrow().contains("TileEntities"));
    }

    @Test
    @DisplayName("a lost entity is refused")
    void problem_entityLost() {
        assertTrue(check(schematic(4903, region(64, 5, 773, 4)), schematic(GAME, region(64, 5, 772, 4))).orElseThrow().contains("Entities"));
    }

    @Test
    @DisplayName("a changed region size is refused")
    void problem_sizeChanged() {
        assertTrue(check(schematic(4903, region(64, 1, 1, 204)), schematic(GAME, region(64, 1, 1, 203))).orElseThrow().contains("changed size"));
    }

    @Test
    @DisplayName("a missing palette is refused")
    void problem_paletteMissing() {
        CompoundData after = schematic(GAME, region(64, 1, 1, 4));
        CompoundData noPalette = region(64, 1, 1, 4);
        noPalette.put("BlockStatePalette", new CompoundData());
        after.getCompound("Regions").put("Region 0", noPalette);
        assertTrue(check(schematic(4903, region(64, 1, 1, 4)), after).orElseThrow().contains("palette"));
    }
}
