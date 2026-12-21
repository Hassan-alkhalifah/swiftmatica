package swiftmatica.mixin;

import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import fi.dy.masa.litematica.render.schematic.FastMeshing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChunkRendererSchematicVbo.class, remap = false)
abstract class MeshInvalidationMixin {
    @Inject(method = "setNeedsUpdate", at = @At("HEAD"))
    private void swiftmatica$dirty(CallbackInfo ci) {
        FastMeshing.dirty((ChunkRendererSchematicVbo) (Object) this);
    }

    // setPosition, deleteGlResources and close all go through clear.
    @Inject(method = "clear", at = @At("HEAD"))
    private void swiftmatica$invalidate(CallbackInfo ci) {
        FastMeshing.invalidate((ChunkRendererSchematicVbo) (Object) this);
    }
}
