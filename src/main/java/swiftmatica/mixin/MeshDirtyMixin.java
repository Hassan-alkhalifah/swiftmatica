package swiftmatica.mixin;

import fi.dy.masa.litematica.render.schematic.ChunkRenderDispatcherSchematic;
import fi.dy.masa.litematica.render.schematic.FastMeshing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChunkRenderDispatcherSchematic.class, remap = false)
abstract class MeshDirtyMixin {
    @Inject(method = "scheduleChunkRender", at = @At("RETURN"))
    private void swiftmatica$dirty(int x, int z, boolean immediate, CallbackInfo ci) {
        FastMeshing.changed(x, z);
    }
}
