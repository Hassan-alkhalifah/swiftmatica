package swiftmatica.kept;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import swiftmatica.Swiftmatica;

/** Sodium normally sees animated sprites when the game writes the quads. A kept mesh skips that step. */
final class AnimatedSprites {

    private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");
    private static final MethodHandle MARK = SODIUM ? find() : null;

    private AnimatedSprites() {
    }

    static boolean supported() {
        return !SODIUM || MARK != null;
    }

    static void mark(TextureAtlasSprite sprite) {
        if (MARK != null) {
            try {
                MARK.invokeExact(sprite);
            } catch (Throwable e) {
                throw new IllegalStateException("Sodium could not mark an animated sprite", e);
            }
        }
    }

    private static MethodHandle find() {
        try {
            Class<?> api = Class.forName("net.caffeinemc.mods.sodium.api.texture.SpriteUtil");
            return MethodHandles.publicLookup().findVirtual(api, "markSpriteActive",
                    MethodType.methodType(void.class, TextureAtlasSprite.class)).bindTo(api.getField("INSTANCE").get(null));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            Swiftmatica.LOGGER.warn("Unknown Sodium version; animated sprites are drawn the normal way", e);
            return null;
        }
    }
}
