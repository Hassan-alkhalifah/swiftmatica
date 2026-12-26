package swiftmatica.kept;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Set;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Which objects never move or change their look inside a schematic, and how to draw one of them. */
interface KeepableModels<T> {

    /** Extra blocks around an object's position, because some models reach past their own block. */
    double MARGIN = 1.5;

    boolean canKeep(T object);

    BlockPos position(T object);

    /** Adds the object to the cell, or returns false when it still has to be drawn the normal way. */
    boolean capture(T object, CellBuilder cell, ModelCapture capture);

    default AABB bounds(T object) {
        return new AABB(position(object)).inflate(MARGIN);
    }

    record Containers(BlockEntityRenderDispatcher dispatcher) implements KeepableModels<BlockEntity> {

        private static final Set<BlockEntityType<?>> TYPES = Set.of(BlockEntityTypes.CHEST, BlockEntityTypes.TRAPPED_CHEST,
                BlockEntityTypes.ENDER_CHEST, BlockEntityTypes.SHULKER_BOX, BlockEntityTypes.DECORATED_POT);

        @Override
        public boolean canKeep(BlockEntity container) {
            return TYPES.contains(container.getType()) && container.hasLevel()
                    && container.getType().isValid(container.getBlockState()) && dispatcher.getRenderer(container) != null;
        }

        @Override
        public BlockPos position(BlockEntity container) {
            return container.getBlockPos();
        }

        @Override
        public boolean capture(BlockEntity container, CellBuilder cell, ModelCapture capture) {
            return capture.capture((pose, out) -> draw(container, cell.origin(), pose, out), cell);
        }

        private void draw(BlockEntity container, BlockPos origin, PoseStack pose, SubmitNodeCollector out) {
            BlockEntityRenderer<BlockEntity, BlockEntityRenderState> renderer = dispatcher.getRenderer(container);
            BlockEntityRenderState state = renderer.createRenderState();
            renderer.extractRenderState(container, state, 0f, Vec3.ZERO, null);
            BlockPos offset = container.getBlockPos().subtract(origin);
            pose.translate(offset.getX(), offset.getY(), offset.getZ());
            renderer.submit(state, pose, out, new CameraRenderState());
        }
    }
}
