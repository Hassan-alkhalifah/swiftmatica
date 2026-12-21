package swiftmatica.mixin;

import fi.dy.masa.litematica.render.schematic.ChunkRenderDispatcherLitematica;
import fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo;
import fi.dy.masa.litematica.render.schematic.FastMeshing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import swiftmatica.Swiftmatica;

@Mixin(value = ChunkRenderDispatcherLitematica.class, remap = false)
abstract class MeshDispatcherMixin {
    @Unique
    private FastMeshing swiftmatica$session() {
        return FastMeshing.forDispatcher((ChunkRenderDispatcherLitematica) (Object) this);
    }

    @Inject(method = "updateChunkNow", at = @At("HEAD"), cancellable = true)
    private void swiftmatica$near(ChunkRendererSchematicVbo renderer, CallbackInfoReturnable<Boolean> cir) {
        if (Swiftmatica.config().backgroundMeshing()) {
            swiftmatica$session().request(renderer, true);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "updateChunkLater", at = @At("HEAD"), cancellable = true)
    private void swiftmatica$later(ChunkRendererSchematicVbo renderer, CallbackInfoReturnable<Boolean> cir) {
        if (Swiftmatica.config().backgroundMeshing()) {
            swiftmatica$session().request(renderer, false);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "updateTransparencyLater", at = @At("HEAD"), cancellable = true)
    private void swiftmatica$resort(ChunkRendererSchematicVbo renderer, CallbackInfoReturnable<Boolean> cir) {
        if (Swiftmatica.config().backgroundMeshing()) {
            swiftmatica$session().resort(renderer);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "runChunkUploads", at = @At("HEAD"), cancellable = true)
    private void swiftmatica$upload(long deadline, CallbackInfoReturnable<Boolean> cir) {
        if (Swiftmatica.config().backgroundMeshing()) {
            cir.setReturnValue(swiftmatica$session().pump(deadline));
        }
    }

    @Inject(method = "hasChunkUpdates", at = @At("HEAD"), cancellable = true)
    private void swiftmatica$idle(CallbackInfoReturnable<Boolean> cir) {
        if (Swiftmatica.config().backgroundMeshing()) cir.setReturnValue(swiftmatica$session().idle());
    }

    @Inject(method = "clearChunkUpdates", at = @At("HEAD"))
    private void swiftmatica$clear(CallbackInfo ci) {
        FastMeshing.clear((ChunkRenderDispatcherLitematica) (Object) this);
    }

    @Inject(method = "stopWorkerThreads", at = @At("HEAD"))
    private void swiftmatica$stop(CallbackInfo ci) {
        FastMeshing.stop();
    }
}
