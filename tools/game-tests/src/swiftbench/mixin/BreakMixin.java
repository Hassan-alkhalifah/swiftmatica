package swiftbench.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-only: makes drawing or recording kept models fail on purpose, to see that the game carries on. */
@Pseudo
@Mixin(targets = "swiftmatica.kept.KeptCellsRenderer", remap = false)
abstract class BreakMixin {
    private static int swiftbench$calls;

    @Inject(method = "prepareParts", at = @At("HEAD"), require = 0)
    private static void swiftbench$fail(CallbackInfo ci) {
        if (Boolean.getBoolean("swiftbench.break") && ++swiftbench$calls == 4000) throw new IllegalStateException("broken on purpose");
    }
}
