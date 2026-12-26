package swiftmatica.mixin;

import com.google.common.collect.ImmutableList;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import fi.dy.masa.litematica.render.schematic.ChunkRenderDataSchematic;
import fi.dy.masa.litematica.render.schematic.WorldRendererSchematic;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import swiftmatica.Swiftmatica;
import swiftmatica.SectionCuller;
import swiftmatica.kept.KeptModels;

/**
 * Every frame Litematica prepares each chest, sign, banner and item frame of the schematic. This takes out the ones that
 * {@link KeptModels} already has, skips containers in sections that are off screen, and collects the results in a plain
 * list: Litematica adds them one by one to a CopyOnWriteArrayList, which copies the whole list each time.
 *
 * <p>Litematica 0.29.1 still has plain lists in these places. The hooks that name the list type therefore come in pairs, and each
 * group makes sure that exactly one of the pair fits.
 */
@Mixin(value = WorldRendererSchematic.class, remap = false)
abstract class WorldRendererSchematicMixin {

    @Unique
    private final List<Object> swiftmatica$prepared = new ArrayList<>();
    @Unique
    private List<Object> swiftmatica$target;
    @Unique
    private SectionCuller swiftmatica$culler;
    @Unique
    private Frustum swiftmatica$frustum;

    @Shadow
    public abstract BlockEntityRenderDispatcher getBlockEntityRenderer();

    @Shadow
    public abstract EntityRenderDispatcher getEntityRenderer();

    @Inject(method = "prepareBlockEntities", at = @At("HEAD"))
    private void swiftmatica$startBlockEntities(Camera camera, Frustum frustum, LevelRenderState states,
            PoseStack matrices, float tickProgress, ProfilerFiller profiler, CallbackInfo ci) {
        swiftmatica$prepared.clear();
        swiftmatica$culler = Swiftmatica.config().optimizeDrawing()
                ? new SectionCuller((minX, minY, minZ, maxX, maxY, maxZ) ->
                        frustum.isVisible(new AABB(minX, minY, minZ, maxX, maxY, maxZ)))
                : null;
        swiftmatica$frustum = frustum;
        KeptModels.beginContainers(getBlockEntityRenderer());
    }

    @Inject(method = "prepareEntities", at = @At("HEAD"))
    private void swiftmatica$startEntities(Camera camera, Frustum frustum, LevelRenderState states,
            DeltaTracker ticks, ProfilerFiller profiler, CallbackInfo ci) {
        swiftmatica$prepared.clear();
        swiftmatica$frustum = frustum;
        KeptModels.beginFrames(getEntityRenderer());
    }

    @Inject(method = "renderBlockEntities", at = @At("HEAD"))
    private void swiftmatica$drawKeptContainers(Camera camera, Frustum frustum, PoseStack matrices, LevelRenderState states,
            SubmitNodeCollector queue, ProfilerFiller profiler, CallbackInfo ci) {
        KeptModels.drawContainers(matrices, queue, camera.position());
    }

    @Inject(method = "renderEntities", at = @At("HEAD"))
    private void swiftmatica$drawKeptFrames(Camera camera, Frustum frustum, PoseStack matrices, LevelRenderState states,
            SubmitNodeCollector queue, ProfilerFiller profiler, CallbackInfo ci) {
        KeptModels.drawFrames(matrices, queue, camera.position());
    }

    @Inject(method = "setWorldAndLoadRenderers", at = @At("HEAD"))
    private void swiftmatica$forgetOldWorld(CallbackInfo ci) {
        KeptModels.clear();
    }

    @ModifyExpressionValue(method = "prepareEntities", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/world/WorldSchematic;getEntitiesByChunk(IILjava/util/function/Predicate;)Lcom/google/common/collect/ImmutableList;"))
    private ImmutableList<Entity> swiftmatica$skipKeptFrames(ImmutableList<Entity> all, @Local ChunkPos chunk) {
        return KeptModels.framesLeft(chunk, all, swiftmatica$frustum);
    }

    /** Keep the normal visibility checks, entity order and submission with the current camera. */
    @WrapOperation(method = "prepareEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"))
    private EntityRenderState swiftmatica$reuseFrame(EntityRenderDispatcher dispatcher, Entity entity, float partialTick,
            Operation<EntityRenderState> original) {
        EntityRenderState state = KeptModels.frameState(entity, partialTick);
        return state != null ? state : original.call(dispatcher, entity, partialTick);
    }

    @Group(name = "containers", min = 1, max = 1)
    @ModifyExpressionValue(method = "prepareBlockEntities", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/render/schematic/ChunkMeshDataSchematic;getBlockEntities()Ljava/util/concurrent/CopyOnWriteArrayList;"))
    private CopyOnWriteArrayList<BlockEntity> swiftmatica$onlyNeeded(CopyOnWriteArrayList<BlockEntity> all,
            @Local ChunkPos chunk, @Local ChunkRenderDataSchematic data) {
        List<BlockEntity> needed = swiftmatica$needed(all, chunk, data);
        return needed.size() == all.size() ? all : new CopyOnWriteArrayList<>(needed);
    }

    @Group(name = "containers", min = 1, max = 1)
    @ModifyExpressionValue(method = "prepareBlockEntities", at = @At(value = "INVOKE",
            target = "Lfi/dy/masa/litematica/render/schematic/ChunkMeshDataSchematic;getBlockEntities()Ljava/util/List;"))
    private List<BlockEntity> swiftmatica$onlyNeededPlain(List<BlockEntity> all,
            @Local ChunkPos chunk, @Local ChunkRenderDataSchematic data) {
        return swiftmatica$needed(all, chunk, data);
    }

    @Unique
    private List<BlockEntity> swiftmatica$needed(List<BlockEntity> all, ChunkPos chunk, ChunkRenderDataSchematic data) {
        SectionCuller culler = swiftmatica$culler;
        List<BlockEntity> left = KeptModels.containersLeft(chunk, all, data.getTimeBuilt(), swiftmatica$frustum);
        List<BlockEntity> onScreen = new ArrayList<>(left.size());
        for (BlockEntity blockEntity : left) {
            BlockPos pos = blockEntity.getBlockPos();
            if (culler == null || culler.inView(pos.getX(), pos.getY(), pos.getZ())) {
                onScreen.add(blockEntity);
            }
        }
        return onScreen;
    }

    /** Litematica also adds null for every container the game rejects; its draw loop skips those, so they are dropped. */
    @Group(name = "states", min = 5, max = 5)
    @WrapOperation(method = {"prepareBlockEntities", "prepareEntities"}, at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/CopyOnWriteArrayList;add(Ljava/lang/Object;)Z"))
    private boolean swiftmatica$collect(CopyOnWriteArrayList<Object> target, Object state, Operation<Boolean> original) {
        return swiftmatica$keep(target, state, original);
    }

    @Group(name = "states", min = 5, max = 5)
    @WrapOperation(method = {"prepareBlockEntities", "prepareEntities"}, at = @At(value = "INVOKE",
            target = "Ljava/util/List;add(Ljava/lang/Object;)Z"))
    private boolean swiftmatica$collectPlain(List<Object> target, Object state, Operation<Boolean> original) {
        return swiftmatica$keep(target, state, original);
    }

    @Unique
    private boolean swiftmatica$keep(List<Object> target, Object state, Operation<Boolean> original) {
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
        swiftmatica$frustum = null;
    }
}
