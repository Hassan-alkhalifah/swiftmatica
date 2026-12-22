package swiftmatica.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import fi.dy.masa.litematica.schematic.conversion.SchematicConverter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import swiftmatica.LitematicaFixers;
import swiftmatica.UpgraderThread;

/** With Litematica 0.29.1 only builds from 1.20 or newer are upgraded, and those need none of its block corrections. */
@Mixin(value = SchematicConverter.class, remap = false)
abstract class UpgraderFixersMixin {
    @ModifyReturnValue(method = "needsPostProcess", at = @At("RETURN"))
    private boolean swiftmatica$skipOldFixers(boolean needed) {
        return needed && !(LitematicaFixers.IGNORE_FILE_VERSION && UpgraderThread.isCurrent());
    }
}
