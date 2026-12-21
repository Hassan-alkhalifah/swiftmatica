package schematicfastload;

import fi.dy.masa.malilib.util.data.tag.CompoundData;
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
        if (!sameSize(before.getCompound(TAG_SIZE), after.getCompound(TAG_SIZE))) {
            return Optional.of("region '" + name + "' changed size");
        }
        // Litematica drops block entities the fixer empties out; any loss means we keep the original file.
        for (String listTag : new String[] {TAG_TILE_ENTITIES, TAG_ENTITIES}) {
            int oldCount = before.getList(listTag).size();
            int newCount = after.getList(listTag).size();
            if (oldCount != newCount) {
                return Optional.of("region '" + name + "' " + listTag + " count " + oldCount + " -> " + newCount);
            }
        }
        return Optional.empty();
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
