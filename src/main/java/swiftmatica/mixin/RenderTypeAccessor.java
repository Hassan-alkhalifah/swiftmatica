package swiftmatica.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderType.class)
public interface RenderTypeAccessor {
    @Accessor("state")
    RenderSetup swiftmatica$state();

    /** The pipeline of the normal pass; blended types have more, but those are never kept. */
    @Accessor("nonOitPipeline")
    RenderPipeline swiftmatica$pipeline();
}
