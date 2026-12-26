package swiftmatica.kept;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.util.Map;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import net.minecraft.resources.Identifier;
import swiftmatica.Swiftmatica;
import swiftmatica.draw.PipelineCopies;
import swiftmatica.mixin.RenderSetupAccessor;
import swiftmatica.mixin.RenderTypeAccessor;

/**
 * Copies of the game's model pipelines whose vertex shader adds a per-cell offset. The offset is added in the shader, not
 * in the matrix, because the game computes fog from the vertex position.
 */
final class OffsetPipelines {

    private static final PipelineCopies COPIES = new PipelineCopies(Map.of(
            Identifier.withDefaultNamespace("core/entity"), Identifier.fromNamespaceAndPath(Swiftmatica.MOD_ID, "core/entity"),
            Identifier.withDefaultNamespace("core/item"), Identifier.fromNamespaceAndPath(Swiftmatica.MOD_ID, "core/item")));

    private OffsetPipelines() {
    }

    /** Only solid models with fixed texture coordinates can be kept; blended ones need sorting by distance every frame. */
    static boolean supports(RenderType type) {
        return type.primitiveTopology() == PrimitiveTopology.QUADS && !type.hasBlending() && !type.sortOnUpload()
                && type.canConsolidateConsecutiveGeometry()
                && defaultTexturing(type)
                && COPIES.supports(pipeline(type));
    }

    static boolean defaultTexturing(RenderType type) {
        return setup(type).swiftmatica$textureTransform() == TextureTransform.DEFAULT_TEXTURING;
    }

    static LayeringTransform layering(RenderType type) {
        return setup(type).swiftmatica$layeringTransform();
    }

    static RenderPipeline withOffset(RenderType type) {
        return COPIES.of(pipeline(type));
    }

    private static RenderPipeline pipeline(RenderType type) {
        return ((RenderTypeAccessor) type).swiftmatica$pipeline();
    }

    private static RenderSetupAccessor setup(RenderType type) {
        RenderSetup setup = ((RenderTypeAccessor) type).swiftmatica$state();
        return (RenderSetupAccessor) (Object) setup;
    }
}
