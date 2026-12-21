package swiftbench.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import swiftbench.SwiftBench;

@Mixin(value = Minecraft.class, remap = false)
abstract class MinecraftMixin {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void swiftbench$frame(CallbackInfo ci) {
        SwiftBench.onFrame();
    }
}
