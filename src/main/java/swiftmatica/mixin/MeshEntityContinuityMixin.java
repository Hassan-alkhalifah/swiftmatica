package swiftmatica.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fi.dy.masa.litematica.render.schematic.WorldRendererSchematic;
import fi.dy.masa.litematica.world.ChunkSchematic;
import fi.dy.masa.litematica.world.ChunkSchematicState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import swiftmatica.Swiftmatica;

@Mixin(value = WorldRendererSchematic.class, remap = false)
abstract class MeshEntityContinuityMixin {
    // Even an intentionally empty replacement must wait for the visible generation's swap.
    @WrapOperation(method = "prepareBlockEntities", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/world/ChunkSchematic;isEmpty()Z"))
    private boolean swiftmatica$empty(ChunkSchematic chunk, Operation<Boolean> original) {
        return original.call(chunk) && !(Swiftmatica.config().backgroundMeshing()
                && chunk.getState().atLeast(ChunkSchematicState.LOADED));
    }

    // The visible column owns its entity lists. Comparing to the next chunk's creation tick would hide them.
    @ModifyExpressionValue(method = "prepareBlockEntities", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/render/schematic/ChunkRenderDataSchematic;getTimeBuilt()J"))
    private long swiftmatica$visibleGeneration(long built) {
        return Swiftmatica.config().backgroundMeshing() ? Long.MAX_VALUE : built;
    }
}
