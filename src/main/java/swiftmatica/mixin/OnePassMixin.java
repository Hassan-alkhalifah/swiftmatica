package swiftmatica.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import fi.dy.masa.litematica.render.IWorldSchematicRenderer;
import fi.dy.masa.litematica.render.schematic.ChunkRenderBatchDrawSimple;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import swiftmatica.draw.OnePassDrawing;

/** Hands the waiting buffers of a whole group to {@link OnePassDrawing} instead of drawing them one by one. */
@Mixin(value = ChunkRenderBatchDrawSimple.class, remap = false)
abstract class OnePassMixin {
    @Shadow
    @Final
    private LinkedBlockingQueue<ChunkRenderBatchDrawSimple.Entry> opaqueQueue;
    @Shadow
    @Final
    private LinkedBlockingQueue<ChunkRenderBatchDrawSimple.Entry> translucentQueue;
    @Shadow
    @Final
    private LinkedBlockingQueue<ChunkRenderBatchDrawSimple.OverlayEntry> overlayQueue;

    @Inject(method = "drainQueue", at = @At("HEAD"), cancellable = true)
    private void swiftmatica$drawBlocks(IWorldSchematicRenderer renderer, RenderTarget target, ChunkSectionLayerGroup group,
            CallbackInfo ci) {
        boolean opaque = group == ChunkSectionLayerGroup.OPAQUE;
        if (OnePassDrawing.usable() && (opaque || group == ChunkSectionLayerGroup.TRANSLUCENT)) {
            OnePassDrawing.blocks(swiftmatica$take(opaque ? opaqueQueue : translucentQueue), renderer, target, opaque);
            ci.cancel();
        }
    }

    @Inject(method = "drainOverlayQueue", at = @At("HEAD"), cancellable = true)
    private void swiftmatica$drawOverlays(IWorldSchematicRenderer renderer, RenderTarget target, CallbackInfo ci) {
        if (OnePassDrawing.usable()) {
            OnePassDrawing.overlays(swiftmatica$take(overlayQueue), renderer, target);
            ci.cancel();
        }
    }

    @Unique
    private static <T> List<T> swiftmatica$take(LinkedBlockingQueue<T> queue) {
        List<T> entries = new ArrayList<>(queue.size());
        queue.drainTo(entries);
        return entries;
    }
}
