package swiftmatica.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import swiftmatica.UpgraderThread;

/** Litematica looks block names up in the registries of the joined world. Before the first join, the game's own ones do. */
@Mixin(value = SchematicWorldHandler.class, remap = false)
abstract class UpgraderRegistryMixin {
    @ModifyReturnValue(method = "getRegistryManager", at = @At("RETURN"))
    private RegistryAccess swiftmatica$withoutWorld(RegistryAccess registries) {
        if (!UpgraderThread.isCurrent() || registries != null && registries.lookup(Registries.BLOCK).isPresent()) {
            return registries;
        }
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }
}
