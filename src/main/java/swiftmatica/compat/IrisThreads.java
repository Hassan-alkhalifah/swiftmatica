package swiftmatica.compat;

import java.lang.invoke.MethodHandles;
import net.fabricmc.loader.api.FabricLoader;
import swiftmatica.Swiftmatica;

/**
 * With a shader pack on, the Iris mod stores more data per vertex, but only while a global flag says that the level is being
 * drawn. A background thread would see that flag on or off at random and mix both layouts, so it opts out for itself.
 */
public final class IrisThreads {

    private static final ThreadLocal<Boolean> SKIP_EXTRA_DATA = FabricLoader.getInstance().isModLoaded("iris") ? find() : null;

    private IrisThreads() {
    }

    /** Vertices written by this thread from now on have the game's normal layout, as Litematica's own columns do. */
    public static void useNormalVertices() {
        if (SKIP_EXTRA_DATA != null) {
            SKIP_EXTRA_DATA.set(true);
        }
    }

    @SuppressWarnings("unchecked")
    private static ThreadLocal<Boolean> find() {
        try {
            Class<?> state = Class.forName("net.irisshaders.iris.vertices.ImmediateState");
            return (ThreadLocal<Boolean>) MethodHandles.publicLookup().findStaticGetter(state, "skipExtension", ThreadLocal.class)
                    .invoke();
        } catch (Throwable e) {
            Swiftmatica.LOGGER.warn("Unknown Iris version; turn backgroundMeshing off if schematics look torn with shaders", e);
            return null;
        }
    }
}
