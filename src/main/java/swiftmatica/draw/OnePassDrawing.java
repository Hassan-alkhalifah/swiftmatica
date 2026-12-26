package swiftmatica.draw;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import fi.dy.masa.litematica.render.schematic.OverlayDraw;
import fi.dy.masa.litematica.render.schematic.OverlayRenderType;
import fi.dy.masa.litematica.util.SchematicWorldRefresher;
import fi.dy.masa.malilib.render.RenderUtils;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.renderer.DynamicGpuData.Transform;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import swiftmatica.Swiftmatica;
import swiftmatica.kept.ShaderPacks;

/**
 * Litematica starts a new render pass for every single overlay buffer of a schematic, which costs more time than drawing most
 * of them. This draws all of them in one pass, in the same order and with the same values. Render thread only.
 */
public final class OnePassDrawing {
    private static final Matrix4fc NO_TEXTURE_CHANGE = new Matrix4f();
    private static final Vector4fc WHITE = new Vector4f(1f, 1f, 1f, 1f);
    private static final Vector3fc NO_OFFSET = new Vector3f();
    /**
     * The overlay lies exactly on the blocks. Litematica keeps it less than one step of the depth buffer in front of them, so
     * rounding can hide strips of it, more so on big faces. This is still far less than anyone can see.
     */
    private static final float DEPTH_STEPS = 16;
    /** Litematica's outlines with a corrected shader: one line is enough where Litematica draws the same edge several times. */
    private static final PipelineCopies OUTLINES = new PipelineCopies(Map.of(Identifier.fromNamespaceAndPath("malilib", "fake_lines"),
            Identifier.fromNamespaceAndPath(Swiftmatica.MOD_ID, "core/outline")), DEPTH_STEPS);
    private static final PipelineCopies SIDES = new PipelineCopies(Map.of(Identifier.fromNamespaceAndPath("malilib", "int_position_color"),
            Identifier.fromNamespaceAndPath("malilib", "int_position_color")), DEPTH_STEPS);
    private static final boolean CORRECTED_OUTLINES = Arrays.stream(OverlayRenderType.values()).map(OverlayRenderType::pipeline)
            .anyMatch(OUTLINES::supports);
    private static boolean broken;
    private static boolean wasUsable = true;

    private OnePassDrawing() {
    }

    /** Shader packs replace the pipelines of each pass, so they keep Litematica's own way. */
    public static boolean usable() {
        return !broken && Swiftmatica.config().optimizeDrawing() && RenderSystem.isOnRenderThread() && !ShaderPacks.inUse();
    }

    /** Joined outlines need the shader that comes with this way of drawing, so builds are made again when it goes or returns. */
    static void rebuildWhenSwitched() {
        boolean usable = usable();
        if (usable != wasUsable) {
            wasUsable = usable;
            SchematicWorldRefresher.INSTANCE.updateAll();
        }
    }

    static RenderPipeline overlay(RenderPipeline original) {
        return !CORRECTED_OUTLINES ? original : OUTLINES.supports(original) ? OUTLINES.of(original) : SIDES.of(original);
    }

    /**
     * Joined outlines and faces need the corrected outline shader. Litematica 0.29.1 has outlines of real lines instead: graphics
     * cards leave those where they are, so the faces must not move either, and joined lines would lose more of their pixels.
     */
    public static boolean canJoin() {
        return CORRECTED_OUTLINES && usable();
    }

    /** A broken frame must not repeat for ever; Litematica's own way takes over from the next frame on. */
    public static void overlays(List<OverlayDraw> waiting) {
        try {
            List<OverlayDraw> draws = waiting.stream().filter(draw -> draw.indexCount() > 0).toList();
            if (!draws.isEmpty()) {
                draw(draws);
            }
        } catch (RuntimeException | LinkageError e) {
            broken = true;
            Swiftmatica.LOGGER.error("Drawing the schematic in one pass failed; Litematica's own way is used until the game restarts", e);
        }
    }

    private static void draw(List<OverlayDraw> draws) {
        // Everything that writes to or grows a buffer has to happen before the pass starts.
        GpuBufferSlice[] positions = RenderSystem.getDynamicUniforms().writeTransforms(draws.stream()
                .map(draw -> new Transform(draw.view(), WHITE, NO_OFFSET, NO_TEXTURE_CHANGE)).toArray(Transform[]::new));
        Map<OverlayRenderType, GpuBuffer> shared = sharedIndices(draws);
        RenderTarget target = RenderUtils.mainTarget();
        GpuTextureView depth = target.hasDepth() ? target.getDepthTextureView() : null;
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Swiftmatica schematic overlay",
                target.getColorTextureView(), Optional.empty(), depth, OptionalDouble.empty())) {
            RenderPipeline current = null;
            GpuBuffer bound = null;
            for (int i = 0; i < positions.length; i++) {
                OverlayDraw draw = draws.get(i);
                if (draw.pipeline() != current) {
                    current = draw.pipeline();
                    pass.setPipeline(RenderSystem.getCompiledPipeline(overlay(current)));
                    RenderSystem.bindDefaultUniforms(pass);
                }
                pass.setUniform("DynamicTransforms", positions[i]);
                pass.setVertexBuffer(0, draw.vertices().slice());
                boolean isShared = draw.indices() == null;
                GpuBuffer indices = isShared ? shared.get(draw.type()) : draw.indices();
                if (indices != bound) {
                    bound = indices;
                    pass.setIndexBuffer(indices, isShared ? RenderSystem.getSequentialBuffer(draw.type().topology()).type() : draw.indexType());
                }
                pass.drawIndexed(draw.indexCount(), 1, 0, 0, 0);
            }
        }
    }

    private static Map<OverlayRenderType, GpuBuffer> sharedIndices(List<OverlayDraw> draws) {
        Map<OverlayRenderType, Integer> longest = new EnumMap<>(OverlayRenderType.class);
        draws.stream().filter(draw -> draw.indices() == null).forEach(draw -> longest.merge(draw.type(), draw.indexCount(), Math::max));
        Map<OverlayRenderType, GpuBuffer> shared = new EnumMap<>(OverlayRenderType.class);
        longest.forEach((type, count) -> shared.put(type, RenderSystem.getSequentialBuffer(type.topology()).getBuffer(count)));
        return shared;
    }
}
