package swiftmatica.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import fi.dy.masa.litematica.render.schematic.WorldRendererSchematic;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import swiftmatica.Swiftmatica;
import swiftmatica.SectionCuller;

/**
 * Every frame Litematica prepares each chest, sign, banner and item frame of the schematic. This skips containers in
 * sections that are off screen, and collects the results in a plain list: Litematica adds them one by one to a
 * CopyOnWriteArrayList, which copies the whole list each time.
 */
@Mixin(value = WorldRendererSchematic.class, remap = false)
abstract class WorldRendererSchematicMixin {

    @Unique
    private final List<Object> swiftmatica$prepared = new ArrayList<>();
    @Unique
    private CopyOnWriteArrayList<Object> swiftmatica$target;
    @Unique
    private SectionCuller swiftmatica$culler;

    @Inject(method = "prepareBlockEntities", at = @At("HEAD"))
    private void swiftmatica$startBlockEntities(Camera camera, Frustum frustum, LevelRenderState states,
            PoseStack matrices, float tickProgress, ProfilerFiller profiler, CallbackInfo ci) {
        swiftmatica$prepared.clear();
        swiftmatica$culler = Swiftmatica.config().optimizeDrawing()
                ? new SectionCuller((minX, minY, minZ, maxX, maxY, maxZ) ->
                        frustum.isVisible(new AABB(minX, minY, minZ, maxX, maxY, maxZ)))
                : null;
    }

    @Inject(method = "prepareEntities", at = @At("HEAD"))
    private void swiftmatica$startEntities(CallbackInfo ci) {
        swiftmatica$prepared.clear();
    }

    @ModifyExpressionValue(method = "prepareBlockEntities", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/render/schematic/ChunkMeshDataSchematic;getBlockEntities()Ljava/util/concurrent/CopyOnWriteArrayList;"))
    private CopyOnWriteArrayList<BlockEntity> swiftmatica$onlyOnScreen(CopyOnWriteArrayList<BlockEntity> all) {
        SectionCuller culler = swiftmatica$culler;
        if (culler == null || all.isEmpty()) {
            return all;
        }
        List<BlockEntity> onScreen = new ArrayList<>(all.size());
        for (BlockEntity blockEntity : all) {
            BlockPos pos = blockEntity.getBlockPos();
            if (culler.inView(pos.getX(), pos.getY(), pos.getZ())) {
                onScreen.add(blockEntity);
            }
        }
        return onScreen.size() == all.size() ? all : new CopyOnWriteArrayList<>(onScreen);
    }

    /** Litematica also adds null for every container the game rejects; its draw loop skips those, so they are dropped. */
    @WrapOperation(method = {"prepareBlockEntities", "prepareEntities"}, at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/CopyOnWriteArrayList;add(Ljava/lang/Object;)Z"))
    private boolean swiftmatica$collect(CopyOnWriteArrayList<Object> target, Object state, Operation<Boolean> original) {
        if (!Swiftmatica.config().optimizeDrawing()) {
            return original.call(target, state);
        }
        swiftmatica$target = target;
        return state != null && swiftmatica$prepared.add(state);
    }

    @Inject(method = {"prepareBlockEntities", "prepareEntities"}, at = @At("RETURN"))
    private void swiftmatica$publish(CallbackInfo ci) {
        if (!swiftmatica$prepared.isEmpty()) {
            swiftmatica$target.addAll(swiftmatica$prepared);
            swiftmatica$prepared.clear();
        }
        swiftmatica$target = null;
        swiftmatica$culler = null;
    }
}
