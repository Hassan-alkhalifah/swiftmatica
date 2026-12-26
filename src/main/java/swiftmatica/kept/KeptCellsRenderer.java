package swiftmatica.kept;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.renderer.DynamicGpuData.Transform;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.FeatureRenderer;
import net.minecraft.client.renderer.feature.FeatureRendererType;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/** Draws kept cells as part of the game's solid models. The vertices stay as they are; only the camera offset is new. */
public final class KeptCellsRenderer implements FeatureRenderer<KeptCellsRenderer.Submit> {

    public static final FeatureRendererType<Submit> TYPE = FeatureRendererType.create("Kept schematic models");

    /** The cells to draw this frame. {@code pose} is the matrix the game would have used for the models themselves. */
    public record Submit(List<KeptCell> cells, Vec3 camera, Matrix4fc pose) implements SubmitNode {
        @Override
        public FeatureRendererType<Submit> featureType() {
            return TYPE;
        }
    }

    /** All parts that share one shader and its textures, and where each of them goes. */
    private record Batch(RenderPipeline pipeline, List<PreparedRenderType.Texture> textures, List<Placed> parts, GpuBufferSlice[] positions) {
    }

    private record Placed(KeptPart part, Vector3f offset) {
    }

    private static final Vector4fc WHITE = new Vector4f(1f, 1f, 1f, 1f);
    private static final Matrix4fc NO_TEXTURE_CHANGE = new Matrix4f();
    private final List<List<Batch>> groups = new ArrayList<>();

    @Override
    public void prepareGroup(FeatureFrameContext context, List<Submit> submits, boolean strictlyOrdered) {
        List<Batch> batches = new ArrayList<>();
        groups.add(batches);
        try {
            for (Submit submit : submits) {
                byRenderType(submit).forEach((type, parts) -> batches.add(prepare(type, parts, submit.pose())));
            }
        } catch (RuntimeException | LinkageError e) {
            batches.clear();
            KeptModels.stopUsing(e);
        }
    }

    @Override
    public void executeGroup(FeatureFrameContext context, OitStage stage, RenderPass renderPass, int groupIndex,
            List<Submit> submits, boolean strictlyOrdered) {
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        for (Batch batch : groups.get(groupIndex)) {
            renderPass.setPipeline(RenderSystem.getCompiledPipeline(batch.pipeline(), renderPass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(renderPass);
            for (PreparedRenderType.Texture texture : batch.textures()) {
                renderPass.setUniform(texture.name(), texture.textureView(), texture.sampler());
            }
            for (int i = 0; i < batch.positions().length; i++) {
                KeptPart part = batch.parts().get(i).part();
                renderPass.setUniform("DynamicTransforms", batch.positions()[i]);
                renderPass.setVertexBuffer(0, part.vertices().slice());
                if (i == 0) {
                    renderPass.setIndexBuffer(indices.getBuffer(), indices.type());
                }
                renderPass.drawIndexed(part.indexCount(), 1, 0, 0, 0);
            }
        }
    }

    @Override
    public void finishExecute(FeatureFrameContext context) {
        groups.clear();
    }

    /** Drawing all parts of one render type together saves switching textures and shaders for every cell. */
    private static Map<RenderType, List<Placed>> byRenderType(Submit submit) {
        Map<RenderType, List<Placed>> sorted = new LinkedHashMap<>();
        for (KeptCell cell : submit.cells()) {
            BlockPos origin = cell.origin();
            Vec3 camera = submit.camera();
            Vector3f offset = new Vector3f((float) (origin.getX() - camera.x), (float) (origin.getY() - camera.y),
                    (float) (origin.getZ() - camera.z));
            for (KeptPart part : cell.parts()) {
                sorted.computeIfAbsent(part.type(), type -> new ArrayList<>()).add(new Placed(part, offset));
            }
        }
        return sorted;
    }

    private static Batch prepare(RenderType type, List<Placed> parts, Matrix4fc pose) {
        PreparedRenderType normal = type.prepare();
        RenderPipeline pipeline = OffsetPipelines.withOffset(type);
        Matrix4f modelView = RenderSystem.getModelViewMatrixCopy().mul(pose);
        Consumer<Matrix4f> layering = OffsetPipelines.layering(type).getModifier();
        if (layering != null) {
            layering.accept(modelView);
        }
        // Makes the shared index buffer large enough now, because it cannot grow while drawing.
        parts.stream().mapToInt(placed -> placed.part().indexCount()).max()
                .ifPresent(RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS)::getBuffer);
        Transform[] transforms = parts.stream().map(placed -> new Transform(modelView, WHITE, placed.offset(), NO_TEXTURE_CHANGE))
                .toArray(Transform[]::new);
        return new Batch(pipeline, normal.textures(), parts, RenderSystem.getDynamicUniforms().writeTransforms(transforms));
    }
}
