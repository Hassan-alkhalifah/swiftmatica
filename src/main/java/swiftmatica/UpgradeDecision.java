package swiftmatica;

/** Whether a .litematic file should be rewritten in the current game's data version. */
public enum UpgradeDecision {
    UPGRADE,
    ALREADY_CURRENT,
    NEWER_THAN_GAME,
    UNSUPPORTED;

    /** The data version of Minecraft 1.16. */
    private static final int MINECRAFT_1_16 = 2566;

    /**
     * @param schematicVersion   the file's "Version" tag (-1 if missing)
     * @param dataVersion        the file's "MinecraftDataVersion" tag (-1 if missing)
     * @param gameDataVersion    the running game's data version
     * @param maxSchematicVersion highest schematic format version the installed Litematica writes
     */
    public static UpgradeDecision decide(int schematicVersion, int dataVersion, int gameDataVersion, int maxSchematicVersion) {
        // Files without a data version make Litematica guess a schema; rewriting them would bake that guess in.
        if (schematicVersion < 1 || schematicVersion > maxSchematicVersion || dataVersion <= 0) {
            return UNSUPPORTED;
        }
        if (dataVersion > gameDataVersion) {
            return NEWER_THAN_GAME;
        }
        if (dataVersion == gameDataVersion && schematicVersion == maxSchematicVersion) {
            return ALREADY_CURRENT;
        }
        return UPGRADE;
    }

    /** For files from before 1.16 Litematica also corrects walls and redstone, which may need the block tags of a world. */
    static boolean needsWorld(int dataVersion) {
        return dataVersion < MINECRAFT_1_16;
    }
}
