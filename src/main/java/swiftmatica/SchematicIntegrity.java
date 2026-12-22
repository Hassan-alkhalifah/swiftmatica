package swiftmatica;

import fi.dy.masa.malilib.util.data.tag.CompoundData;
import fi.dy.masa.malilib.util.data.tag.ListData;
import java.util.Optional;
import java.util.Set;

/**
 * Compares a schematic as read from disk with the upgraded copy before the original is replaced.
 * The data fixer may rewrite names and NBT, but the shape of the build must not change.
 */
public final class SchematicIntegrity {

    static final String TAG_REGIONS = "Regions";
    static final String TAG_BLOCK_STATES = "BlockStates";
    static final String TAG_PALETTE = "BlockStatePalette";
    static final String TAG_SIZE = "Size";
    static final String TAG_TILE_ENTITIES = "TileEntities";
    static final String TAG_ENTITIES = "Entities";
    static final String TAG_DATA_VERSION = "MinecraftDataVersion";
    static final String TAG_VERSION = "Version";
    private static final String TAG_BLOCK_NAME = "Name";
    private static final String AIR = "minecraft:air";
    private static final String TAG_ID = "id";
    private static final String BED = "minecraft:bed";

    private SchematicIntegrity() {
    }

    /** @return a reason when the upgraded data is not safe to write, or empty when it is. */
    public static Optional<String> problem(CompoundData original, CompoundData upgraded, int expectedDataVersion, int expectedVersion) {
        if (upgraded.getIntOrDefault(TAG_DATA_VERSION, -1) != expectedDataVersion) {
            return Optional.of("upgraded data version is " + upgraded.getIntOrDefault(TAG_DATA_VERSION, -1));
        }
        if (upgraded.getIntOrDefault(TAG_VERSION, -1) != expectedVersion) {
            return Optional.of("upgraded schematic version is " + upgraded.getIntOrDefault(TAG_VERSION, -1));
        }
        CompoundData before = original.getCompound(TAG_REGIONS);
        CompoundData after = upgraded.getCompound(TAG_REGIONS);
        Set<String> names = before.getKeys();
        if (names.isEmpty()) {
            return Optional.of("original has no regions");
        }
        if (!names.equals(after.getKeys())) {
            return Optional.of("region names differ: " + names + " vs " + after.getKeys());
        }
        for (String name : names) {
            Optional<String> regionProblem = regionProblem(name, before.getCompound(name), after.getCompound(name));
            if (regionProblem.isPresent()) {
                return regionProblem;
            }
        }
        return Optional.empty();
    }

    private static Optional<String> regionProblem(String name, CompoundData before, CompoundData after) {
        long[] oldStates = before.getLongArray(TAG_BLOCK_STATES);
        long[] newStates = after.getLongArray(TAG_BLOCK_STATES);
        if (oldStates == null || newStates == null || newStates.length == 0) {
            return Optional.of("region '" + name + "' lost its block data");
        }
        if (oldStates.length != newStates.length) {
            return Optional.of("region '" + name + "' block data length " + oldStates.length + " -> " + newStates.length);
        }
        if (!after.contains(TAG_PALETTE, CompoundDataTypes.LIST)) {
            return Optional.of("region '" + name + "' has no block palette");
        }
        ListData oldPalette = before.getList(TAG_PALETTE);
        ListData newPalette = after.getList(TAG_PALETTE);
        if (oldPalette.size() != newPalette.size()) {
            return Optional.of("region '" + name + "' block palette size " + oldPalette.size() + " -> " + newPalette.size());
        }
        // Litematica reads every block it does not know as air, for example when a mod is missing.
        if (airEntries(newPalette) > airEntries(oldPalette)) {
            return Optional.of("region '" + name + "' has blocks this game does not know; they would turn into air");
        }
        if (!sameSize(before.getCompound(TAG_SIZE), after.getCompound(TAG_SIZE))) {
            return Optional.of("region '" + name + "' changed size");
        }
        // Litematica drops block entities the fixer empties out; any loss means we keep the original file.
        for (String listTag : new String[] {TAG_TILE_ENTITIES, TAG_ENTITIES}) {
            int oldCount = countWithoutBeds(before.getList(listTag));
            int newCount = countWithoutBeds(after.getList(listTag));
            if (oldCount != newCount) {
                return Optional.of("region '" + name + "' " + listTag + " count " + oldCount + " -> " + newCount);
            }
        }
        return Optional.empty();
    }

    /** Minecraft 26.2 and newer store nothing for beds, so Litematica 0.29.2 drops their entries, which only held the position. */
    private static int countWithoutBeds(ListData list) {
        int count = 0;
        for (int i = 0; i < list.size(); i++) {
            if (!BED.equals(list.getCompoundAt(i).getStringOrDefault(TAG_ID, ""))) {
                count++;
            }
        }
        return count;
    }

    private static int airEntries(ListData palette) {
        int count = 0;
        for (int i = 0; i < palette.size(); i++) {
            if (AIR.equals(palette.getCompoundAt(i).getStringOrDefault(TAG_BLOCK_NAME, ""))) {
                count++;
            }
        }
        return count;
    }

    private static boolean sameSize(CompoundData a, CompoundData b) {
        for (String axis : new String[] {"x", "y", "z"}) {
            if (a.getIntOrDefault(axis, Integer.MIN_VALUE) != b.getIntOrDefault(axis, Integer.MAX_VALUE)) {
                return false;
            }
        }
        return true;
    }

    /** NBT type ids used by {@link CompoundData#contains(String, int)}. */
    static final class CompoundDataTypes {
        static final int LIST = 9;

        private CompoundDataTypes() {
        }
    }
}
