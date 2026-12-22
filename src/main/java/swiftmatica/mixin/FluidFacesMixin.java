package swiftmatica.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fi.dy.masa.litematica.render.schematic.block.FluidModelRendererSchematic;
import fi.dy.masa.litematica.render.schematic.SnapshotFluids;
import fi.dy.masa.malilib.config.options.ConfigBooleanHotkeyed;
import fi.dy.masa.malilib.util.position.LayerRange;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = FluidModelRendererSchematic.class, remap = false)
abstract class FluidFacesMixin {
    @WrapOperation(method = "tesselateSchematic", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/color/block/BlockTintSource;colorInWorld("
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I"))
    private int swiftmatica$tint(BlockTintSource tint, BlockState state, BlockAndTintGetter view,
            BlockPos pos, Operation<Integer> original) {
        return (Object) this instanceof SnapshotFluids fluids ? fluids.tint(pos) : original.call(tint, state, view, pos);
    }

    @WrapOperation(method = {"shouldRenderTopFace", "shouldRenderBottomFace"}, at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/data/DataManager;getRenderLayerRange()Lfi/dy/masa/malilib/util/position/LayerRange;"))
    private LayerRange swiftmatica$range(Operation<LayerRange> original) {
        return (Object) this instanceof SnapshotFluids fluids ? fluids.range : original.call();
    }

    // The only two boolean reads are the operands of the same conjunction.
    @WrapOperation(method = {"shouldRenderTopFace", "shouldRenderBottomFace"}, at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/malilib/config/options/ConfigBooleanHotkeyed;getBooleanValue()Z"), require = 4)
    private boolean swiftmatica$inner(ConfigBooleanHotkeyed setting, Operation<Boolean> original) {
        return (Object) this instanceof SnapshotFluids fluids ? fluids.inner : original.call(setting);
    }
}
