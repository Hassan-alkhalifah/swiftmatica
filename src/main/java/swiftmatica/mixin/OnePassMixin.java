package swiftmatica.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import fi.dy.masa.litematica.render.schematic.ChunkRenderGpuBuffers;
import fi.dy.masa.litematica.render.schematic.OverlayDraw;
import fi.dy.masa.litematica.render.schematic.OverlayRenderType;
import fi.dy.masa.litematica.render.schematic.WorldRendererSchematic;
import java.util.ArrayList;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import swiftmatica.draw.OnePassDrawing;

/** Collects the overlay buffers of a frame for {@link OnePassDrawing}. Blocks need no such change: this Litematica draws them together. */
@Mixin(value = WorldRendererSchematic.class, remap = false)
abstract class OnePassMixin {
    @Unique
    private final List<OverlayDraw> swiftmatica$waiting = new ArrayList<>();

    @WrapOperation(method = "renderBlockOverlay", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/render/schematic/WorldRendererSchematic;drawOverlayInternal(Lfi/dy/masa/litematica/render/schematic/OverlayRenderType;Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lfi/dy/masa/litematica/render/schematic/ChunkRenderGpuBuffers;I[FZZ)V"))
    private void swiftmatica$collect(WorldRendererSchematic self, OverlayRenderType type, RenderPipeline pipeline,
            ChunkRenderGpuBuffers buffers, int color, float[] offset, boolean useColor, boolean useOffset, Operation<Void> original) {
        if (OnePassDrawing.usable() && !useColor && !useOffset) {
            swiftmatica$waiting.add(OverlayDraw.of(type, pipeline, buffers, RenderSystem.getModelViewMatrixCopy()));
        } else {
            original.call(self, type, pipeline, buffers, color, offset, useColor, useOffset);
        }
    }

    @Inject(method = "renderBlockOverlays", at = @At("RETURN"))
    private void swiftmatica$drawTogether(CallbackInfo ci) {
        if (!swiftmatica$waiting.isEmpty()) {
            List<OverlayDraw> draws = List.copyOf(swiftmatica$waiting);
            swiftmatica$waiting.clear();
            OnePassDrawing.overlays(draws);
        }
    }
}
