package swiftmatica.kept;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedBlockModelSubmit;
import net.fabricmc.fabric.api.client.renderer.v1.render.submit.ExtendedItemSubmit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.BlockModelFeatureRenderer;
import net.minecraft.client.renderer.feature.FeatureRendererMap;
import net.minecraft.client.renderer.feature.FeatureRendererType;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.rendertype.RenderType;
import swiftmatica.mixin.FeatureRenderDispatcherAccessor;
import swiftmatica.mixin.RenderTypeFeatureRendererInvoker;

/**
 * Lets the game draw one object as usual, but records the finished vertices instead of putting them on screen. Because the
 * game's own code makes the vertices, the kept models look the same as the normal ones, also with resource packs.
 * Render thread only.
 */
public final class ModelCapture implements AutoCloseable {

    /** Draws one object; positions are relative to the cell's origin. */
    @FunctionalInterface
    interface Drawing {
        void draw(PoseStack pose, SubmitNodeCollector out);
    }

    private record Recording(ByteBufferBuilder memory, BufferBuilder vertices) {
    }

    private static final int RECORDING_BYTES = 1 << 14;
    /** The extended types are the same models submitted through Fabric's rendering API, which item frames use. */
    private static final Set<FeatureRendererType<?>> RECORDABLE = Set.of(ModelFeatureRenderer.TYPE, ItemFeatureRenderer.TYPE,
            BlockModelFeatureRenderer.TYPE, ExtendedItemSubmit.TYPE, ExtendedBlockModelSubmit.TYPE);

    private static ModelCapture active;

    private final SubmitNodeStorage storage = new SubmitNodeStorage();
    private final Map<RenderType, Recording> recordings = new LinkedHashMap<>();
    private final Deque<ByteBufferBuilder> spareMemory = new ArrayDeque<>();
    private boolean unsupported;

    /** Called by the game whenever it asks where to write a model's vertices; null means "draw normally". */
    public static VertexConsumer redirect(RenderType type) {
        ModelCapture capture = active;
        return capture == null ? null : capture.verticesFor(type);
    }

    /** Adds the object to the cell, or returns false and adds nothing when it needs something a kept mesh cannot do. */
    boolean capture(Drawing drawing, CellBuilder target) {
        unsupported = false;
        List<SubmitNode> nodes;
        try {
            drawing.draw(new PoseStack(), storage);
            nodes = takeSolidNodes();
        } finally {
            storage.drainPhases(phase -> phase.sortInto((node, ordered) -> { }));
        }
        if (nodes.isEmpty()) {
            return false;
        }
        active = this;
        try {
            nodes.forEach(this::buildVertices);
        } finally {
            active = null;
            finishRecordings(target);
        }
        return !unsupported;
    }

    @Override
    public void close() {
        spareMemory.forEach(ByteBufferBuilder::close);
        spareMemory.clear();
    }

    /** Empty when the object also draws text, shadows, see-through parts or anything else outside the solid phase. */
    private List<SubmitNode> takeSolidNodes() {
        List<SubmitNode> nodes = new ArrayList<>();
        for (Int2ObjectMap.Entry<SubmitNodeCollection> entry : storage.getSubmitsPerOrder().int2ObjectEntrySet()) {
            SubmitNodeCollection collection = entry.getValue();
            for (FeatureRenderPhase<?> phase : collection.allPhases()) {
                if (!phase.isEmpty() && (entry.getIntKey() != 0 || phase != collection.solid)) {
                    return List.of();
                }
            }
            collection.solid.sortInto((node, ordered) -> nodes.add(node));
        }
        boolean recordable = storage.seeThrough().isEmpty()
                && nodes.stream().allMatch(node -> RECORDABLE.contains(node.featureType()));
        return recordable ? nodes : List.of();
    }

    private void buildVertices(SubmitNode node) {
        FeatureRendererMap renderers = ((FeatureRenderDispatcherAccessor) Minecraft.getInstance().gameRenderer
                .featureRenderDispatcher()).swiftmatica$featureRenderers();
        // The recordable renderers only read the submitted nodes, so they need no frame context.
        ((RenderTypeFeatureRendererInvoker) renderers.getOrThrow(node.featureType())).swiftmatica$buildGroup(null, List.of(node));
    }

    private VertexConsumer verticesFor(RenderType type) {
        unsupported |= !OffsetPipelines.supports(type);
        return recordings.computeIfAbsent(type, this::startRecording).vertices();
    }

    private Recording startRecording(RenderType type) {
        ByteBufferBuilder memory = spareMemory.isEmpty() ? new ByteBufferBuilder(RECORDING_BYTES) : spareMemory.pop();
        return new Recording(memory, new BufferBuilder(memory, type.primitiveTopology(), type.format()));
    }

    private void finishRecordings(CellBuilder target) {
        recordings.forEach((type, recording) -> {
            try (MeshData mesh = recording.vertices().build()) {
                if (mesh != null && !unsupported) {
                    target.append(type, mesh);
                }
            }
            spareMemory.push(recording.memory());
        });
        recordings.clear();
    }
}
