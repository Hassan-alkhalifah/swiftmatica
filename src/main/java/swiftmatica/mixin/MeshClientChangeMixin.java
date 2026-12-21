package swiftmatica.mixin;

import fi.dy.masa.litematica.render.schematic.FastMeshing;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import swiftmatica.Swiftmatica;

@Mixin(value = LevelChunk.class, remap = false)
abstract class MeshClientChangeMixin {
    // Include local predictions and neighboring samples before the server-verified Litematica notification.
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void swiftmatica$clientEdit(BlockPos pos, BlockState state, int flags,
            CallbackInfoReturnable<BlockState> cir) {
        if (cir.getReturnValue() != null && Swiftmatica.config().backgroundMeshing()
                && ((LevelChunk) (Object) this).getLevel() instanceof ClientLevel) {
            FastMeshing.edited(pos);
        }
    }

    // A full packet may reuse the same LevelChunk and replace the palettes without calling setBlockState.
    @Inject(method = "replaceWithPacketData", at = @At("RETURN"))
    private void swiftmatica$packet(CallbackInfo ci) {
        var chunk = (LevelChunk) (Object) this;
        if (Swiftmatica.config().backgroundMeshing() && chunk.getLevel() instanceof ClientLevel) {
            FastMeshing.changed(chunk.getPos().x(), chunk.getPos().z());
        }
    }
}
