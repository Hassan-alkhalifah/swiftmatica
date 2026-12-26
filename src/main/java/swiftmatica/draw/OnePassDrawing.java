package swiftmatica.draw;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.render.IWorldSchematicRenderer;
import fi.dy.masa.litematica.render.schematic.ChunkRenderBatchDrawSimple.Entry;
import fi.dy.masa.litematica.render.schematic.ChunkRenderBatchDrawSimple.OverlayEntry;
import fi.dy.masa.litematica.render.schematic.buffers.ChunkRenderGpuBuffers;
import fi.dy.masa.litematica.util.SchematicWorldRefresher;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicGpuData.Transform;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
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
 * Litematica starts a new render pass for every single buffer of a schematic, which costs more time than drawing most of
 * them. This draws all buffers of a group in one pass, in the same order and with the same values. Render thread only.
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
    private static boolean broken;
    private static boolean wasUsable = true;

    private record Draw(RenderPipeline pipeline, PrimitiveTopology shape, ChunkRenderGpuBuffers buffers) {
    }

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
        return OUTLINES.supports(original) ? OUTLINES.of(original) : SIDES.of(original);
    }

    /** @param opaque solid parts may change places, because the depth buffer decides what is seen; blended ones may not */
    public static void blocks(List<Entry> entries, IWorldSchematicRenderer renderer, RenderTarget target, boolean opaque) {
        attempt(() -> {
            List<Entry> ordered = new ArrayList<>(entries);
            if (opaque) {
                ordered.sort(Comparator.comparingInt(entry -> entry.layer().ordinal()));
            }
            List<Draw> draws = new ArrayList<>(ordered.size());
            List<Transform> transforms = new ArrayList<>(ordered.size());
            Matrix4f view = RenderSystem.getModelViewMatrixCopy();
            Vector4fc ghost = new Vector4f(1f, 1f, 1f, (float) Configs.Visuals.GHOST_BLOCK_ALPHA.getDoubleValue());
            for (Entry entry : ordered) {
                if (add(draws, entry.pipeline(), PrimitiveTopology.QUADS, entry.buffers(renderer))) {
                    Vector3f offset = offset(entry.origin(), entry.cameraX(), entry.cameraY(), entry.cameraZ());
                    transforms.add(new Transform(view, entry.renderAsTranslucent() ? ghost : WHITE, offset, NO_TEXTURE_CHANGE));
                }
            }
            if (!draws.isEmpty()) {
                draw(() -> "Swiftmatica schematic blocks", target, draws, transforms, blockTextures(renderer));
            }
        });
    }

    public static void overlays(List<OverlayEntry> entries, IWorldSchematicRenderer renderer, RenderTarget target) {
        attempt(() -> {
            List<Draw> draws = new ArrayList<>(entries.size());
            List<Transform> transforms = new ArrayList<>(entries.size());
            Matrix4f view = RenderSystem.getModelViewMatrixCopy();
            for (OverlayEntry entry : entries) {
                // Litematica 0.30.2 joins the corners of a line as if it were a square, which cuts a notch into every line.
                PrimitiveTopology shape = OUTLINES.supports(entry.pipeline()) ? PrimitiveTopology.LINES : PrimitiveTopology.QUADS;
                if (add(draws, overlay(entry.pipeline()), shape, entry.buffers(renderer))) {
                    Vector3f offset = offset(entry.origin(), entry.cameraX(), entry.cameraY(), entry.cameraZ());
                    transforms.add(new Transform(new Matrix4f(view).translate(offset), WHITE, NO_OFFSET, NO_TEXTURE_CHANGE));
                }
            }
            if (!draws.isEmpty()) {
                draw(() -> "Swiftmatica schematic overlay", target, draws, transforms, pass -> { });
            }
        });
    }

    /** A broken frame must not repeat for ever; Litematica's own way takes over from the next frame on. */
    private static void attempt(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException | LinkageError e) {
            broken = true;
            Swiftmatica.LOGGER.error("Drawing the schematic in one pass failed; Litematica's own way is used until the game restarts", e);
        }
    }

    private static boolean add(List<Draw> draws, RenderPipeline pipeline, PrimitiveTopology shape, ChunkRenderGpuBuffers buffers) {
        return buffers != null && !buffers.isClosed() && buffers.getIndexCount() > 0 && draws.add(new Draw(pipeline, shape, buffers));
    }

    private static Vector3f offset(BlockPos origin, double cameraX, double cameraY, double cameraZ) {
        return new Vector3f((float) (origin.getX() - cameraX), (float) (origin.getY() - cameraY), (float) (origin.getZ() - cameraZ));
    }

    @SuppressWarnings("deprecation")
    private static Consumer<RenderPass> blockTextures(IWorldSchematicRenderer renderer) {
        Minecraft mc = Minecraft.getInstance();
        GpuTextureView atlas = mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).textureView();
        var terrainFix = renderer.getLegacyTerrainFixUniform();
        terrainFix.updateBuffer(atlas.getWidth(0), atlas.getHeight(0), 1.0f);
        return pass -> {
            pass.setUniform("LegacyTerrainFix", terrainFix.getCurrentBufferSlice());
            pass.setUniform("Sampler0", atlas, renderer.getGpuSampler());
            pass.setUniform("Sampler2", mc.gameRenderer.lightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        };
    }

    private static void draw(Supplier<String> name, RenderTarget target, List<Draw> draws, List<Transform> transforms,
            Consumer<RenderPass> textures) {
        // Everything that writes to or grows a buffer has to happen before the pass starts.
        GpuBufferSlice[] positions = RenderSystem.getDynamicUniforms().writeTransforms(transforms.toArray(Transform[]::new));
        Map<PrimitiveTopology, GpuBuffer> shared = sharedIndices(draws);
        GpuTextureView depth = target.hasDepth() ? target.getDepthTextureView() : null;
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(name, RenderPassLayouts.COLOR_DEPTH, target.getColorTextureView(), depth)) {
            RenderPipeline current = null;
            GpuBuffer bound = null;
            for (int i = 0; i < positions.length; i++) {
                Draw draw = draws.get(i);
                if (draw.pipeline() != current) {
                    current = draw.pipeline();
                    pass.setPipeline(RenderSystem.getCompiledPipeline(current, pass.activeSubpass()));
                    RenderSystem.bindDefaultUniforms(pass);
                    textures.accept(pass);
                }
                ChunkRenderGpuBuffers buffers = draw.buffers();
                GpuBuffer indices = buffers.getIndexBuffer();
                pass.setUniform("DynamicTransforms", positions[i]);
                pass.setVertexBuffer(0, buffers.getVertexBuffer().slice());
                boolean isShared = indices == null;
                if (isShared) {
                    indices = shared.get(draw.shape());
                }
                if (indices != bound) {
                    bound = indices;
                    pass.setIndexBuffer(indices, isShared ? RenderSystem.getSequentialBuffer(draw.shape()).type() : buffers.getIndexType());
                }
                pass.drawIndexed(buffers.getIndexCount(), 1, 0, 0, 0);
            }
        }
    }

    private static Map<PrimitiveTopology, GpuBuffer> sharedIndices(List<Draw> draws) {
        Map<PrimitiveTopology, Integer> longest = new EnumMap<>(PrimitiveTopology.class);
        draws.stream().filter(draw -> draw.buffers().getIndexBuffer() == null)
                .forEach(draw -> longest.merge(draw.shape(), draw.buffers().getIndexCount(), Math::max));
        Map<PrimitiveTopology, GpuBuffer> shared = new EnumMap<>(PrimitiveTopology.class);
        longest.forEach((shape, count) -> shared.put(shape, RenderSystem.getSequentialBuffer(shape).getBuffer(count)));
        return shared;
    }
}
