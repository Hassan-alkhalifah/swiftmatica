package swiftmatica.kept;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import swiftmatica.Swiftmatica;

/** Asks the Iris mod, when it is installed, whether a shader pack is on. */
public final class ShaderPacks {

    private static final boolean INSTALLED = FabricLoader.getInstance().isModLoaded("iris");
    private static final MethodHandle IN_USE = INSTALLED ? find() : null;

    private ShaderPacks() {
    }

    public static boolean inUse() {
        if (!INSTALLED) {
            return false;
        }
        if (IN_USE == null) {
            return true;
        }
        try {
            return (boolean) IN_USE.invokeExact();
        } catch (Throwable e) {
            throw new IllegalStateException("Iris did not answer", e);
        }
    }

    private static MethodHandle find() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object instance = api.getMethod("getInstance").invoke(null);
            return MethodHandles.publicLookup().findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class))
                    .bindTo(instance);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Swiftmatica.LOGGER.warn("Unknown Iris version; chests and item frames are drawn the normal way", e);
            return null;
        }
    }
}
