package swiftmatica.kept;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Set;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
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

    void draw(T object, BlockPos origin, PoseStack pose, SubmitNodeCollector out);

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
        public void draw(BlockEntity container, BlockPos origin, PoseStack pose, SubmitNodeCollector out) {
            BlockEntityRenderer<BlockEntity, BlockEntityRenderState> renderer = dispatcher.getRenderer(container);
            BlockEntityRenderState state = renderer.createRenderState();
            renderer.extractRenderState(container, state, 0f, Vec3.ZERO, null);
            BlockPos offset = container.getBlockPos().subtract(origin);
            pose.translate(offset.getX(), offset.getY(), offset.getZ());
            renderer.submit(state, pose, out, new CameraRenderState());
        }
    }

    record ItemFrames(EntityRenderDispatcher dispatcher) implements KeepableModels<Entity> {

        /** Maps update, clocks and compasses turn, and player heads load their skin later. */
        private static final Set<Item> CHANGING_ITEMS =
                Set.of(Items.FILLED_MAP, Items.CLOCK, Items.COMPASS, Items.RECOVERY_COMPASS, Items.PLAYER_HEAD);

        @Override
        public boolean canKeep(Entity entity) {
            return entity instanceof ItemFrame frame
                    && (entity.getType() == EntityTypes.ITEM_FRAME || entity.getType() == EntityTypes.GLOW_ITEM_FRAME)
                    && !CHANGING_ITEMS.contains(frame.getItem().getItem()) && MoreCullingFrames.canBePaused();
        }

        @Override
        public BlockPos position(Entity frame) {
            return frame.blockPosition();
        }

        @Override
        public void draw(Entity frame, BlockPos origin, PoseStack pose, SubmitNodeCollector out) {
            ItemFrameRenderState state = (ItemFrameRenderState) dispatcher.extractEntity(frame, 0f);
            if (state.item.isAnimated()) {
                return;
            }
            MoreCullingFrames.pauseWhile(() -> dispatcher.submit(state, new CameraRenderState(), state.x - origin.getX(),
                    state.y - origin.getY(), state.z - origin.getZ(), pose, out));
        }
    }
}
