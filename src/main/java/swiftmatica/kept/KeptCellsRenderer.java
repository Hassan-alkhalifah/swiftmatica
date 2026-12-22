package swiftmatica.kept;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.renderer.StagedVertexBuffer;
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

    private record Draw(PreparedRenderType type, KeptPart part) {
    }

    private record Placed(KeptPart part, Vector3f offset) {
    }

    private final List<List<Draw>> groups = new ArrayList<>();

    @Override
    public void prepareGroup(FeatureFrameContext context, List<Submit> submits, boolean strictlyOrdered) {
        List<Draw> draws = new ArrayList<>();
        groups.add(draws);
        try {
            for (Submit submit : submits) {
                byRenderType(submit).forEach((type, parts) -> prepareParts(type, parts, submit.pose(), draws));
            }
        } catch (RuntimeException e) {
            draws.clear();
            KeptModels.stopUsing(e);
        }
    }

    @Override
    public void executeGroup(FeatureFrameContext context, OitStage stage, RenderPass renderPass, int groupIndex,
            List<Submit> submits, boolean strictlyOrdered) {
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        for (Draw draw : groups.get(groupIndex)) {
            draw.type().drawFromBuffer(new StagedVertexBuffer.ExecuteInfo(draw.part().vertices(), null, indices.type(), 0, 0,
                    draw.part().indexCount(), PrimitiveTopology.QUADS), renderPass);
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

    private static void prepareParts(RenderType type, List<Placed> parts, Matrix4fc pose, List<Draw> out) {
        PreparedRenderType normal = type.prepare();
        RenderPipeline pipeline = OffsetPipelines.withOffset(type);
        Matrix4f modelView = RenderSystem.getModelViewMatrixCopy().mul(pose);
        Consumer<Matrix4f> layering = OffsetPipelines.layering(type).getModifier();
        if (layering != null) {
            layering.accept(modelView);
        }
        for (Placed placed : parts) {
            // Makes the shared index buffer large enough now, because it cannot grow while drawing.
            RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).getBuffer(placed.part().indexCount());
            var transforms = RenderSystem.getDynamicUniforms().writeTransform(modelView, new Vector4f(1f, 1f, 1f, 1f),
                    placed.offset(), new Matrix4f());
            out.add(new Draw(new PreparedRenderType(normal.name(), stage -> stage == null ? pipeline : null, transforms,
                    normal.textures()), placed.part()));
        }
    }
}
