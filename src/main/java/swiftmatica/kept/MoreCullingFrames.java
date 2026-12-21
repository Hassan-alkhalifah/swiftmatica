package swiftmatica.kept;

import java.lang.reflect.Field;
import net.fabricmc.loader.api.FabricLoader;
import swiftmatica.Swiftmatica;

/**
 * The More Culling mod leaves out the sides of an item frame that face away from the camera. A kept frame is seen from all
 * sides later, so that is paused while recording one.
 */
final class MoreCullingFrames {

    private static final String MOD_ID = "moreculling";
    private static final boolean INSTALLED = FabricLoader.getInstance().isModLoaded(MOD_ID);
    private static final Object CONFIG;
    private static final Field ENABLED;

    static {
        Object config = null;
        Field enabled = null;
        if (INSTALLED) {
            try {
                config = Class.forName("ca.fxco.moreculling.MoreCulling").getField("CONFIG").get(null);
                enabled = config.getClass().getField("useCustomItemFrameRenderer");
                enabled.getBoolean(config);
            } catch (ReflectiveOperationException | RuntimeException e) {
                enabled = null;
                Swiftmatica.LOGGER.warn("Unknown More Culling version; item frames are drawn the normal way", e);
            }
        }
        CONFIG = config;
        ENABLED = enabled;
    }

    private MoreCullingFrames() {
    }

    static boolean canBePaused() {
        return !INSTALLED || ENABLED != null;
    }

    static void pauseWhile(Runnable drawing) {
        if (!INSTALLED) {
            drawing.run();
            return;
        }
        try {
            boolean before = ENABLED.getBoolean(CONFIG);
            ENABLED.setBoolean(CONFIG, false);
            try {
                drawing.run();
            } finally {
                ENABLED.setBoolean(CONFIG, before);
            }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("More Culling's settings cannot be changed", e);
        }
    }
}
