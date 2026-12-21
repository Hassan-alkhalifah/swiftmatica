package swiftmatica.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import fi.dy.masa.litematica.render.schematic.FastMeshing;
import fi.dy.masa.litematica.world.ChunkManagerSchematic;
import fi.dy.masa.litematica.world.ChunkSchematic;
import fi.dy.masa.litematica.world.ChunkSchematicState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import swiftmatica.Swiftmatica;

@Mixin(value = ChunkSchematic.class, remap = false)
abstract class MeshSchematicChangeMixin {
    // Placement normally writes a private proto chunk. Only in-place edits affect an existing snapshot.
    @ModifyReturnValue(method = "setBlockState", at = @At("RETURN"))
    private BlockState swiftmatica$edit(BlockState previous, BlockPos pos, BlockState state, int flags) {
        var chunk = (ChunkSchematic) (Object) this;
        if (previous != null && Swiftmatica.config().backgroundMeshing()
                && chunk.getState().atLeast(ChunkSchematicState.LOADED)
                && chunk.getLevel().getChunkSource() instanceof ChunkManagerSchematic source
                && source.getChunkIfExists(pos.getX() >> 4, pos.getZ() >> 4) == chunk) {
            FastMeshing.edited(pos);
        }
        return previous;
    }
}
