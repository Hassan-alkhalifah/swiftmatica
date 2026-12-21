package schematicfastload.mixin;

import fi.dy.masa.litematica.render.LitematicaRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import schematicfastload.SchematicFastLoad;

/**
 * Litematica builds schematic chunk meshes on the render thread until this deadline. With its default
 * renderThreadNoTimeout=true the deadline is Long.MAX_VALUE, so a freshly loaded build is meshed in one frame.
 */
@Mixin(value = LitematicaRenderer.class, remap = false)
abstract class LitematicaRendererMixin {

    @Shadow
    private long finishTimeNano;

    @Inject(method = "calculateFinishTime", at = @At("TAIL"))
    private void schematicfastload$limitMeshBuildTime(CallbackInfo ci) {
        long budget = SchematicFastLoad.config().renderBudgetNanos();
        if (budget > 0) {
            this.finishTimeNano = System.nanoTime() + budget;
        }
    }
}
