package swiftmatica.kept;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import net.minecraft.resources.Identifier;
import swiftmatica.Swiftmatica;
import swiftmatica.mixin.RenderSetupAccessor;
import swiftmatica.mixin.RenderTypeAccessor;

/**
 * Copies of the game's model pipelines whose vertex shader adds a per-cell offset. The offset is added in the shader, not
 * in the matrix, because the game computes fog from the vertex position.
 */
final class OffsetPipelines {

    private static final Map<Identifier, Identifier> OFFSET_SHADERS = Map.of(
            Identifier.withDefaultNamespace("core/entity"), Identifier.fromNamespaceAndPath(Swiftmatica.MOD_ID, "core/entity"),
            Identifier.withDefaultNamespace("core/item"), Identifier.fromNamespaceAndPath(Swiftmatica.MOD_ID, "core/item"));

    private static final Map<RenderPipeline, RenderPipeline> COPIES = new IdentityHashMap<>();

    private OffsetPipelines() {
    }

    /** Only solid models with a still texture can be kept; blended ones need sorting by distance every frame. */
    static boolean supports(RenderType type) {
        return type.primitiveTopology() == PrimitiveTopology.QUADS && !type.hasBlending() && !type.sortOnUpload()
                && type.canConsolidateConsecutiveGeometry()
                && setup(type).swiftmatica$textureTransform() == TextureTransform.DEFAULT_TEXTURING
                && OFFSET_SHADERS.containsKey(pipeline(type).getShaders().get(ShaderType.VERTEX));
    }

    static LayeringTransform layering(RenderType type) {
        return setup(type).swiftmatica$layeringTransform();
    }

    static RenderPipeline withOffset(RenderType type) {
        return COPIES.computeIfAbsent(pipeline(type), OffsetPipelines::copy);
    }

    private static RenderPipeline pipeline(RenderType type) {
        return ((RenderTypeAccessor) type).swiftmatica$pipeline();
    }

    private static RenderSetupAccessor setup(RenderType type) {
        RenderSetup setup = ((RenderTypeAccessor) type).swiftmatica$state();
        return (RenderSetupAccessor) (Object) setup;
    }

    private static RenderPipeline copy(RenderPipeline original) {
        Map<ShaderType, Identifier> shaders = new EnumMap<>(original.getShaders());
        shaders.computeIfPresent(ShaderType.VERTEX, (type, id) -> OFFSET_SHADERS.get(id));
        ColorTargetState[] targets = original.getColorTargetStates().toArray(ColorTargetState[]::new);
        VertexFormat[] formats = original.getVertexFormatBindings().toArray(VertexFormat[]::new);
        RenderPipeline.Snippet everything = new RenderPipeline.Snippet(shaders, Optional.of(original.getShaderDefines()),
                Optional.of(original.getBindGroupLayouts()), targets, targets.length,
                Optional.ofNullable(original.getDepthStencilState()), Optional.of(original.getPolygonMode()),
                Optional.of(original.isCull()), formats, Optional.of(original.getPrimitiveTopology()), original.pushConstantSize());
        return RenderPipeline.builder(everything)
                .withLocation(Identifier.fromNamespaceAndPath(Swiftmatica.MOD_ID, original.getLocation().getPath()))
                .build();
    }
}
