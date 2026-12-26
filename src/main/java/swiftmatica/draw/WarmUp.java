package swiftmatica.draw;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.render.schematic.ChunkRenderLayers;
import fi.dy.masa.litematica.render.schematic.OverlayRenderType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.InvalidateRenderStateCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import swiftmatica.Swiftmatica;
import swiftmatica.kept.KeptModels;

/**
 * The game compiles a shader when it is first used, and loads classes the same way. For the first schematic of a session that
 * adds up to a visible stutter, so this does it ahead of time, one small step per tick after joining a world. Render thread only.
 */
public final class WarmUp {
    /** Leaves the first second to the game, which has enough to do then. */
    private static final int WAIT_TICKS = 20;
    private static final Deque<Runnable> STEPS = new ArrayDeque<>();
    private static boolean planned;

    private WarmUp() {
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(WarmUp::tick);
        // Resource packs throw away all compiled shaders. Whatever is still compiled takes no time to ask for again.
        InvalidateRenderStateCallback.EVENT.register(() -> planned = false);
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            planned = false;
            STEPS.clear();
            return;
        }
        OnePassDrawing.rebuildWhenSwitched();
        if (!planned && mc.player.tickCount > WAIT_TICKS) {
            planned = true;
            STEPS.clear();
            if (OnePassDrawing.usable()) {
                STEPS.addAll(KeptModels.warmUp(mc.level));
                STEPS.add(() -> pipelines().forEach(pipeline -> STEPS.add(() -> compile(pipeline))));
            }
        }
        Runnable step = STEPS.poll();
        if (step != null) {
            try {
                step.run();
            } catch (RuntimeException | LinkageError e) {
                // Not needed for anything to work, and a real problem shows up again when it is used.
                Swiftmatica.LOGGER.debug("Could not prepare a part of the first schematic", e);
            }
        }
    }

    private static List<RenderPipeline> pipelines() {
        boolean translucent = Configs.Visuals.RENDER_BLOCKS_AS_TRANSLUCENT.getBooleanValue();
        boolean colliding = Configs.Visuals.RENDER_COLLIDING_SCHEMATIC_BLOCKS.getBooleanValue();
        boolean through = Configs.Visuals.SCHEMATIC_OVERLAY_RENDER_THROUGH.getBooleanValue();
        List<RenderPipeline> pipelines = new ArrayList<>(List.of(ChunkRenderLayers.getPipeline(ChunkSectionLayer.SOLID, translucent, colliding),
                ChunkRenderLayers.getPipeline(ChunkSectionLayer.CUTOUT, translucent, colliding),
                ChunkRenderLayers.getPipeline(ChunkSectionLayer.TRANSLUCENT, translucent, colliding)));
        // Which kinds of overlay there are depends on the version of Litematica.
        for (OverlayRenderType type : OverlayRenderType.values()) {
            pipelines.add(OnePassDrawing.overlay(through ? type.renderThrough() : type.pipeline()));
        }
        return pipelines;
    }

    public static void compile(RenderPipeline pipeline) {
        RenderSystem.getCompiledPipelineNullable(pipeline, RenderPassLayouts.COLOR_DEPTH.subpass(0));
    }
}
