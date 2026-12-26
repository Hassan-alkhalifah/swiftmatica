package swiftmatica.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import fi.dy.masa.litematica.gui.GuiSchematicLoad;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.gui.button.ButtonBase;
import fi.dy.masa.malilib.gui.button.IButtonActionHandler;
import fi.dy.masa.malilib.gui.widgets.WidgetFileBrowserBase.DirectoryEntry;
import fi.dy.masa.malilib.util.GuiUtils;
import fi.dy.masa.malilib.util.InfoUtils;
import java.nio.file.Path;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import swiftmatica.BackgroundLoad;
import swiftmatica.BackgroundLoad.Click;
import swiftmatica.Swiftmatica;

/**
 * Litematica 0.30.2 reads the file inside the click, which stops the game until it is done. This ends the click there and
 * repeats it with the finished schematic. Litematica 0.30.3 reads in the background itself and no longer has the call that
 * starts all of this, so nothing here is required to be found.
 */
@Mixin(targets = "fi.dy.masa.litematica.gui.GuiSchematicLoad$ButtonListener", remap = false)
abstract class LoadButtonMixin {
    @Unique
    private static final String READ = "Lfi/dy/masa/litematica/schematic/LitematicaSchematic;createFromFile(Ljava/nio/file/Path;Ljava/lang/String;)Lfi/dy/masa/litematica/schematic/LitematicaSchematic;";

    @Shadow
    @Final
    private GuiSchematicLoad gui;

    @Inject(method = "handleAction", at = @At(value = "INVOKE", target = READ), cancellable = true, require = 0)
    private void swiftmatica$readInBackground(ButtonBase button, int mouseButton, CallbackInfoReturnable<Boolean> cir,
            @Local DirectoryEntry entry) {
        if (BackgroundLoad.finishing() == null && Swiftmatica.config().backgroundLoading()) {
            BackgroundLoad.start(entry, () -> ((IButtonActionHandler) this).handleAction(button, mouseButton));
            cir.setReturnValue(true);
        }
    }

    @WrapOperation(method = "handleAction", at = @At(value = "INVOKE", target = READ), require = 0)
    private LitematicaSchematic swiftmatica$alreadyRead(Path folder, String name, Operation<LitematicaSchematic> original) {
        Click click = BackgroundLoad.finishing();
        return click == null ? original.call(folder, name) : click.schematic();
    }

    @ModifyExpressionValue(method = "handleAction", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/gui/widgets/WidgetSchematicBrowser;getLastSelectedEntry()Ljava/lang/Object;"), require = 0)
    private Object swiftmatica$sameFile(Object selected) {
        Click click = BackgroundLoad.finishing();
        return click == null ? selected : click.entry();
    }

    @ModifyExpressionValue(method = "handleAction", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;position()Lnet/minecraft/world/phys/Vec3;"), require = 0)
    private Vec3 swiftmatica$samePlace(Vec3 now) {
        Click click = BackgroundLoad.finishing();
        return click == null || click.position() == null ? now : click.position();
    }

    @ModifyExpressionValue(method = "handleAction", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/malilib/util/input/InputUtils;isShiftDown()Z"), require = 0)
    private boolean swiftmatica$sameKeys(boolean now) {
        Click click = BackgroundLoad.finishing();
        return click == null ? now : click.shiftDown();
    }

    @ModifyExpressionValue(method = "handleAction", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/data/DataManager;getCreatePlacementOnLoad()Z"), require = 0)
    private boolean swiftmatica$sameChoice(boolean now) {
        Click click = BackgroundLoad.finishing();
        return click == null ? now : click.placeIt();
    }

    @WrapOperation(method = "handleAction", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/gui/GuiSchematicLoad;addMessage(Lfi/dy/masa/malilib/gui/Message$MessageType;Ljava/lang/String;[Ljava/lang/Object;)V"),
            require = 0)
    private void swiftmatica$visibleMessage(GuiSchematicLoad menu, MessageType type, String key, Object[] args, Operation<Void> original) {
        if (swiftmatica$menuWasClosed()) {
            InfoUtils.showGuiOrInGameMessage(type, key, args);
        } else {
            original.call(menu, type, key, args);
        }
    }

    /** A material list must not jump in front of a player who has closed the menu and is playing again. */
    @WrapOperation(method = "handleAction", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/malilib/gui/GuiBase;openGui(Lnet/minecraft/client/gui/screens/Screen;)V"), require = 0)
    private void swiftmatica$noSurprise(Screen screen, Operation<Void> original) {
        if (swiftmatica$menuWasClosed()) {
            InfoUtils.showGuiOrInGameMessage(MessageType.INFO, "%s is ready; click the button again to open it",
                    BackgroundLoad.finishing().entry().name());
        } else {
            original.call(screen);
        }
    }

    @Unique
    private boolean swiftmatica$menuWasClosed() {
        return BackgroundLoad.finishing() != null && GuiUtils.getCurrentScreen() != gui;
    }
}
