package swiftbench.mixin;

import fi.dy.masa.litematica.render.schematic.SchematicRenderState;
import fi.dy.masa.litematica.render.schematic.WorldRendererSchematic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import swiftbench.SwiftBench;

/** Priority above the mod under test, so these timers sit outside its hooks. */
@Mixin(value = WorldRendererSchematic.class, remap = false, priority = 2000)
abstract class WorldRendererTimerMixin {
    @Shadow public abstract SchematicRenderState getSchematicRenderState();

    @Inject(method = "prepareBlockEntities", at = @At("HEAD"))
    private void swiftbench$be0(CallbackInfo ci) { SwiftBench.phaseStart(); }
    @Inject(method = "prepareBlockEntities", at = @At("RETURN"))
    private void swiftbench$be1(CallbackInfo ci) { SwiftBench.phaseEnd(0, getSchematicRenderState(), "blockEntityStates"); }
    @Inject(method = "prepareEntities", at = @At("HEAD"))
    private void swiftbench$en0(CallbackInfo ci) { SwiftBench.phaseStart(); }
    @Inject(method = "prepareEntities", at = @At("RETURN"))
    private void swiftbench$en1(CallbackInfo ci) { SwiftBench.phaseEnd(1, getSchematicRenderState(), "entityStates"); }
}
