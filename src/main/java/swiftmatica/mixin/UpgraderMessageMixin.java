package swiftmatica.mixin;

import fi.dy.masa.malilib.gui.Message;
import fi.dy.masa.malilib.util.InfoUtils;
import fi.dy.masa.malilib.util.StringUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import swiftmatica.Swiftmatica;
import swiftmatica.UpgraderThread;

/** Text may only be measured on the main thread, so Litematica's messages about a background upgrade go to the log. */
@Mixin(value = InfoUtils.class, remap = false)
abstract class UpgraderMessageMixin {
    @Inject(method = "showGuiOrInGameMessage(Lfi/dy/masa/malilib/gui/Message$MessageType;ILjava/lang/String;[Ljava/lang/Object;)V",
            at = @At("HEAD"), cancellable = true)
    private static void swiftmatica$log(Message.MessageType type, int lifeTime, String key, Object[] args, CallbackInfo ci) {
        if (UpgraderThread.isCurrent()) {
            Swiftmatica.LOGGER.warn("Message from Litematica: {}", StringUtils.translate(key, args));
            ci.cancel();
        }
    }
}
