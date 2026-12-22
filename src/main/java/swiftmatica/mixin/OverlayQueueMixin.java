package swiftmatica.mixin;

import fi.dy.masa.litematica.render.schematic.ChunkRenderBatchDrawSimple;
import java.util.concurrent.LinkedBlockingQueue;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Litematica queues every visible overlay each frame but empties the queue only while the overlay is shown. With the
 * overlay hidden the queue would grow for as long as you play, and showing it again would draw all of it in one frame.
 */
@Mixin(value = ChunkRenderBatchDrawSimple.class, remap = false)
abstract class OverlayQueueMixin {
    @Shadow
    @Final
    private LinkedBlockingQueue<?> overlayQueue;

    @Inject(method = "extractLoadedChunks", at = @At("HEAD"))
    private void swiftmatica$dropOldFrames(CallbackInfoReturnable<Integer> cir) {
        overlayQueue.clear();
    }
}
