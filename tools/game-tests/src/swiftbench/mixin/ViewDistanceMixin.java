package swiftbench.mixin;

import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets the old way draw far containers too, so both ways should give the same picture. */
@Mixin(BlockEntityRenderer.class)
interface ViewDistanceMixin {
    @Inject(method = "getViewDistance", at = @At("HEAD"), cancellable = true)
    private void swiftbench$far(CallbackInfoReturnable<Integer> cir) {
        if (Boolean.getBoolean("swiftbench.far")) cir.setReturnValue(1024);
    }
}
