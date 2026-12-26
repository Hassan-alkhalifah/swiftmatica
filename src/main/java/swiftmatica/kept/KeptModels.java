package swiftmatica.kept;

import com.google.common.collect.ImmutableList;
import com.mojang.blaze3d.vertex.PoseStack;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.malilib.util.position.LayerRange;
import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.FabricOrderedSubmitNodeCollector;
import net.fabricmc.fabric.api.client.rendering.v1.FeatureRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.InvalidateRenderStateCallback;
import net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhases;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import swiftmatica.Swiftmatica;
import swiftmatica.draw.WarmUp;

/**
 * Litematica builds every chest and item frame of a schematic again for every single frame. They never move, so this builds
 * them once, keeps the result on the graphics card and only draws it. Whatever cannot be kept goes back to Litematica.
 * Render thread only.
 */
public final class KeptModels {

    private static final boolean DYNAMIC_LIGHTS = FabricLoader.getInstance().isModLoaded("lambdynlights");

    private static ModelCapture capture;
    private static KeptColumns<BlockEntity, KeepableModels.Containers> containers;
    private static KeptColumns<Entity, ItemFrames> frames;
    private static boolean broken;

    private KeptModels() {
    }

    public static void register() {
        FeatureRendererRegistry.register(KeptCellsRenderer.TYPE, KeptCellsRenderer::new);
        // Resource packs and video settings change textures and models, so everything has to be made again.
        InvalidateRenderStateCallback.EVENT.register(KeptModels::clear);
    }

    /** Keeps one chest and one item frame that nobody sees, which loads everything the first schematic needs. */
    public static List<Runnable> warmUp(ClientLevel level) {
        if (!usable()) {
            return List.of();
        }
        Minecraft mc = Minecraft.getInstance();
        return List.of(() -> {
            ChestBlockEntity chest = new ChestBlockEntity(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
            chest.setLevel(level);
            keepUnseen(new KeepableModels.Containers(mc.getBlockEntityRenderDispatcher()), chest);
        }, () -> keepUnseen(Items.STONE, level), () -> keepUnseen(Items.SHULKER_BOX, level));
    }

    private static void keepUnseen(Item item, ClientLevel level) {
        Minecraft mc = Minecraft.getInstance();
        ItemFrame frame = new ItemFrame(level, BlockPos.ZERO, Direction.NORTH);
        // It never enters the world, but its renderer asks for the number that entities get there.
        frame.setId(Integer.MIN_VALUE);
        frame.setItem(new ItemStack(item), false);
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        // The game knows a camera only while it draws a frame.
        dispatcher.prepare(mc.gameRenderer.mainCamera(), mc.player);
        try {
            keepUnseen(new ItemFrames(dispatcher), frame);
        } finally {
            dispatcher.resetCamera();
        }
    }

    private static <T> void keepUnseen(KeepableModels<T> models, T object) {
        try (CellBuilder cell = new CellBuilder(BlockPos.ZERO)) {
            if (models.canKeep(object) && models.capture(object, cell, capture())) {
                cell.include(models.bounds(object));
                try (KeptCell kept = cell.upload()) {
                    kept.parts().forEach(part -> WarmUp.compile(OffsetPipelines.withOffset(part.type())));
                }
            }
        }
    }

    public static void beginContainers(BlockEntityRenderDispatcher dispatcher) {
        if (broken) {
            clear();
            return;
        }
        if (containers == null) {
            containers = new KeptColumns<>(() -> new KeepableModels.Containers(dispatcher));
        }
        containers.begin(System.nanoTime());
    }

    public static void beginFrames(EntityRenderDispatcher dispatcher) {
        if (broken) {
            clear();
            return;
        }
        if (frames == null) {
            frames = new KeptColumns<>(() -> new ItemFrames(dispatcher));
        }
        frames.begin(System.nanoTime());
    }

    /** @param timeBuilt when Litematica last built this chunk; every build makes a new list as well */
    public static List<BlockEntity> containersLeft(ChunkPos chunk, List<BlockEntity> all, long timeBuilt, Frustum frustum) {
        if (all.isEmpty() || !usable()) {
            return all;
        }
        return orElse(all, () -> {
            ContentFingerprint content = new ContentFingerprint();
            content.add(all);
            content.add(all.size());
            content.add(Long.hashCode(timeBuilt));
            return containers.select(chunk, key(content), ImmutableList.copyOf(all), container -> inLayers(container.getBlockPos()),
                    frustum, capture(), System.nanoTime());
        });
    }

    public static ImmutableList<Entity> framesLeft(ChunkPos chunk, ImmutableList<Entity> all, Frustum frustum) {
        if (frames == null) {
            return all;
        }
        frames.deselect();
        // LambDynamicLights can raise the block light of a stationary frame, even in a schematic.
        if (all.isEmpty() || !usable() || (DYNAMIC_LIGHTS && Configs.Visuals.RENDER_FAKE_LIGHTING_LEVEL.getIntegerValue() < 15)) {
            return all;
        }
        return orElse(all, () -> {
            ContentFingerprint content = new ContentFingerprint();
            for (Entity entity : all) {
                content.add(entity);
                if (entity instanceof ItemFrame frame) {
                    content.add(frame.getItem());
                    content.add(frame.getRotation());
                }
            }
            return frames.select(chunk, key(content), all, entity -> inLayers(BlockPos.containing(entity.position())),
                    frustum, capture(), System.nanoTime());
        });
    }

    public static ItemFrameRenderState frameState(Entity entity, float partialTick) {
        if (broken || frames == null || frames.selected() == null) {
            return null;
        }
        return frames.selected().state(entity, partialTick);
    }

    public static void drawContainers(PoseStack pose, SubmitNodeCollector out, Vec3 camera) {
        draw(containers, pose, out, camera);
    }

    public static void drawFrames(PoseStack pose, SubmitNodeCollector out, Vec3 camera) {
        draw(frames, pose, out, camera);
    }

    public static void clear() {
        if (containers != null) {
            containers.close();
        }
        if (frames != null) {
            frames.close();
        }
        if (capture != null) {
            capture.close();
        }
        containers = null;
        frames = null;
        capture = null;
    }

    private static void draw(KeptColumns<?, ?> columns, PoseStack pose, SubmitNodeCollector out, Vec3 camera) {
        if (columns == null) {
            return;
        }
        List<KeptCell> cells = columns.onScreen();
        if (!cells.isEmpty()) {
            ((FabricOrderedSubmitNodeCollector) out.order(0)).submitCustom(SubmitRenderPhases.SOLID,
                    new KeptCellsRenderer.Submit(cells, camera, new Matrix4f(pose.last().pose())));
        }
    }

    /** Shader packs draw models with their own programs, and real light can change at any time; both need the normal way. */
    private static boolean usable() {
        return !broken && Swiftmatica.config().keepModels()
                && Configs.Visuals.ENABLE_SCHEMATIC_FAKE_LIGHTING.getBooleanValue() && !ShaderPacks.inUse();
    }

    private static <L> L orElse(L fallback, Supplier<? extends L> work) {
        try {
            return work.get();
        } catch (RuntimeException | LinkageError e) {
            stopUsing(e);
            return fallback;
        }
    }

    /** The kept models may still be in use by the current frame, so they are only freed when the next one starts. */
    static void stopUsing(Throwable cause) {
        if (!broken) {
            broken = true;
            Swiftmatica.LOGGER.error("Keeping models failed; chests and item frames are drawn the normal way until the game restarts", cause);
        }
    }

    private static ModelCapture capture() {
        if (capture == null) {
            capture = new ModelCapture();
        }
        return capture;
    }

    private static ColumnKey key(ContentFingerprint content) {
        LayerRange range = DataManager.getRenderLayerRange();
        return new ColumnKey(content.value(), new ColumnKey.Layers(range.getLayerMode().name(), range.getAxis(),
                range.getMinLayerBoundary(), range.getMaxLayerBoundary()),
                Configs.Visuals.RENDER_FAKE_LIGHTING_LEVEL.getIntegerValue());
    }

    private static boolean inLayers(BlockPos pos) {
        return DataManager.getRenderLayerRange().isPositionWithinRange(pos.getX(), pos.getY(), pos.getZ());
    }
}
