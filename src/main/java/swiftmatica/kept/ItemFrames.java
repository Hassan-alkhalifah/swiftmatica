package swiftmatica.kept;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * The item frames of one column. Most become part of the kept mesh. Glass, ice and enchanted items must be sorted by distance
 * in every frame, so they are still submitted normally, but what the game works out about them first is kept.
 */
final class ItemFrames implements KeepableModels<Entity> {

    /** Maps update, clocks and compasses turn, and player heads load their skin later. */
    private static final Set<Item> CHANGING_ITEMS =
            Set.of(Items.FILLED_MAP, Items.CLOCK, Items.COMPASS, Items.RECOVERY_COMPASS, Items.PLAYER_HEAD);

    private final EntityRenderDispatcher dispatcher;
    private final Map<Entity, ItemFrameRenderState> states = new IdentityHashMap<>();

    ItemFrames(EntityRenderDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Override
    public boolean canKeep(Entity entity) {
        return entity instanceof ItemFrame frame
                && (entity.getType() == EntityTypes.ITEM_FRAME || entity.getType() == EntityTypes.GLOW_ITEM_FRAME)
                && !CHANGING_ITEMS.contains(frame.getItem().getItem());
    }

    @Override
    public BlockPos position(Entity frame) {
        return frame.blockPosition();
    }

    @Override
    public boolean capture(Entity frame, CellBuilder cell, ModelCapture capture) {
        ItemFrameRenderState state = (ItemFrameRenderState) dispatcher.extractEntity(frame, 0f);
        FrameItem item = FrameItem.of(((ItemFrame) frame).getItem(), state.item.isAnimated());
        if (item.look() == FrameItem.Look.STILL && MoreCullingFrames.canBePaused()
                && capture.capture((pose, out) -> draw(state, cell.origin(), pose, out), cell)) {
            cell.animate(item.sprites());
            return true;
        }
        if (item.look() != FrameItem.Look.UNKNOWN) {
            states.put(frame, state);
        }
        return false;
    }

    /** @return what the game would work out about this frame now, or null if that has to be done again */
    ItemFrameRenderState state(Entity frame, float partialTick) {
        ItemFrameRenderState state = states.get(frame);
        if (state != null) {
            state.distanceToCameraSq = dispatcher.distanceToSqr(frame);
            state.ageInTicks = frame.tickCount + partialTick;
        }
        return state;
    }

    private void draw(ItemFrameRenderState state, BlockPos origin, PoseStack pose, SubmitNodeCollector out) {
        MoreCullingFrames.pauseWhile(() -> dispatcher.submit(state, new CameraRenderState(), state.x - origin.getX(),
                state.y - origin.getY(), state.z - origin.getZ(), pose, out));
    }
}
