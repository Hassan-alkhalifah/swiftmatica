package swiftmatica.draw;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import swiftmatica.Swiftmatica;

/** Copies of pipelines with another vertex shader or a bigger distance to the surface below. Render thread only. */
public final class PipelineCopies {
    private final Map<Identifier, Identifier> shaders;
    private final float depthSteps;
    private final Map<RenderPipeline, RenderPipeline> copies = new IdentityHashMap<>();

    /** @param shaders which vertex shader takes the place of which */
    public PipelineCopies(Map<Identifier, Identifier> shaders) {
        this(shaders, 0);
    }

    /** @param depthSteps how many of the smallest possible steps the copies are at least in front of surfaces at the same depth */
    public PipelineCopies(Map<Identifier, Identifier> shaders, float depthSteps) {
        this.shaders = Map.copyOf(shaders);
        this.depthSteps = depthSteps;
    }

    public boolean supports(RenderPipeline original) {
        return shaders.containsKey(original.getShaders().get(ShaderType.VERTEX));
    }

    /** @return the copy, or the original if none of the shaders fits */
    public RenderPipeline of(RenderPipeline original) {
        return supports(original) ? copies.computeIfAbsent(original, this::copy) : original;
    }

    private DepthStencilState inFront(DepthStencilState depth) {
        return new DepthStencilState(depth.depthTest(), depth.writeDepth(), depth.depthBiasScaleFactor(),
                Math.max(depth.depthBiasConstant(), depthSteps), depth.stencilTest());
    }

    private RenderPipeline copy(RenderPipeline original) {
        Map<ShaderType, Identifier> changed = new EnumMap<>(original.getShaders());
        changed.computeIfPresent(ShaderType.VERTEX, (type, id) -> shaders.get(id));
        ColorTargetState[] targets = original.getColorTargetStates().toArray(ColorTargetState[]::new);
        VertexFormat[] formats = original.getVertexFormatBindings().toArray(VertexFormat[]::new);
        RenderPipeline.Snippet everything = new RenderPipeline.Snippet(changed, Optional.of(original.getShaderDefines()),
                Optional.of(original.getBindGroupLayouts()), targets, targets.length,
                Optional.ofNullable(original.getDepthStencilState()).map(this::inFront), Optional.of(original.getPolygonMode()),
                Optional.of(original.isCull()), formats, Optional.of(original.getPrimitiveTopology()), original.pushConstantSize());
        return RenderPipeline.builder(everything)
                .withLocation(Identifier.fromNamespaceAndPath(Swiftmatica.MOD_ID, original.getLocation().getPath()))
                .build();
    }
}
