package swiftmatica.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import swiftmatica.kept.ModelCapture;

/** Sends a model's vertices to {@link ModelCapture} while it is recording one; otherwise changes nothing. */
@Mixin(RenderTypeFeatureRenderer.class)
abstract class RenderTypeFeatureRendererMixin {

    @Inject(method = "getVertexBuilder", at = @At("HEAD"), cancellable = true)
    private void swiftmatica$redirect(RenderType type, CallbackInfoReturnable<VertexConsumer> cir) {
        VertexConsumer recording = ModelCapture.redirect(type);
        if (recording != null) {
            cir.setReturnValue(recording);
        }
    }
}
