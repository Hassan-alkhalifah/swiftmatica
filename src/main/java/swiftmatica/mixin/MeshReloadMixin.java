package swiftmatica.mixin;

import fi.dy.masa.litematica.render.schematic.block.BlockModelCacheSchematic;
import fi.dy.masa.litematica.render.schematic.FastMeshing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlockModelCacheSchematic.class, remap = false)
abstract class MeshReloadMixin {
    @Inject(method = "onReloadResources", at = @At("HEAD"))
    private void swiftmatica$reload(CallbackInfo ci) {
        FastMeshing.reload();
    }
}
