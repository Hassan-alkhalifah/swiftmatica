package swiftmatica;

import fi.dy.masa.litematica.schematic.conversion.SchematicConverter;
import java.util.Arrays;

/**
 * After the game's data fixer, Litematica corrects walls, redstone, skulls, banners and signs of old builds. Litematica 0.29.1 does
 * that for every build from an older game version and gets some of it wrong: powered redstone dots become crosses, for example. Since
 * 0.29.2 it looks at the version of the file and leaves builds from Minecraft 1.20 or newer alone. An upgraded file is saved, so
 * Swiftmatica must not let such a mistake into it.
 */
public final class LitematicaFixers {
    /** The first data version that needs none of these corrections: snapshot 23w12a, on the way to Minecraft 1.20. */
    static final int NOT_NEEDED_SINCE = 3442;

    public static final boolean IGNORE_FILE_VERSION = Arrays.stream(SchematicConverter.class.getMethods())
            .anyMatch(m -> m.getName().equals("createForLitematica") && m.getParameterCount() == 0);

    private LitematicaFixers() {
    }
}
