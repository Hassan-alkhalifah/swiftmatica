// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.render.IWorldSchematicRenderer;
import fi.dy.masa.litematica.render.schematic.ao.AOLightmap;
import fi.dy.masa.litematica.render.schematic.ao.AOProcessor;
import fi.dy.masa.litematica.render.schematic.block.BlockModelCacheSchematic;
import fi.dy.masa.litematica.render.schematic.cache.ChunkCacheSchematic;
import fi.dy.masa.litematica.util.IgnoreBlockRegistry;
import fi.dy.masa.litematica.util.OverlayType;
import fi.dy.masa.malilib.data.CachedTagUtils;
import fi.dy.masa.malilib.util.position.IntBoundingBox;
import fi.dy.masa.malilib.util.position.LayerRange;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.block.dispatch.WeightedVariants;
import net.minecraft.client.renderer.block.dispatch.multipart.MultiPartModel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import net.minecraft.world.phys.Vec3;
import swiftmatica.mesh.OverlayModels;

/** Captured on the render thread. All mutable scratch objects transfer to one job. */
final class ColumnInput {
    final BlockPos origin;
    final Vec3 camera;
    final MeshOptions options;
    final LayerRange range;
    final List<IntBoundingBox> boxes;
    final FrozenRegion schematic, client;
    final AOProcessor ao = AOProcessor.get(new AOLightmap());
    final SnapshotFluids fluids;
    final Map<BlockState, BlockStateModel> models = new IdentityHashMap<>();
    final Map<BlockState, BlockStateModel> overlayModels = new IdentityHashMap<>();
    final Set<Block> ignored = Collections.newSetFromMap(new IdentityHashMap<>());
    final Set<Block> air = Collections.newSetFromMap(new IdentityHashMap<>());
    final Map<Block, Object> groups = new IdentityHashMap<>();
    final Int2ObjectOpenHashMap<int[]> tints = new Int2ObjectOpenHashMap<>();

    ColumnInput(ChunkRendererSchematicVbo renderer, ClientLevel level, Vec3 camera, MeshOptions options,
            List<IntBoundingBox> parts, OverlayModels<BlockState, BlockStateModel> alternatives) {
        this.origin = renderer.getOrigin().immutable();
        this.camera = camera;
        this.options = options;
        range = DataManager.getRenderLayerRange().copy();
        var bounds = new IntBoundingBox(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + 15, origin.getY() + renderer.world.getHeight() - 1, origin.getZ() + 15);
        boxes = parts.stream().map(bounds::createIntersectingBox).filter(Objects::nonNull)
                .map(range::getClampedRenderBoundingBox).filter(Objects::nonNull).toList();
        int bottom = boxes.stream().mapToInt(IntBoundingBox::minY).min().orElse(origin.getY());
        int top = boxes.stream().mapToInt(IntBoundingBox::maxY).max().orElse(bottom);
        var view = new ChunkCacheSchematic(renderer.world, level, origin, 2);
        schematic = new FrozenRegion(view, bottom, top, options.fakeLight());
        client = new FrozenRegion(new ChunkCacheSchematic(level, level, origin, 2), bottom, top, 0);
        var cache = BlockModelCacheSchematic.INSTANCE;
        fluids = new SnapshotFluids(cache.fluidStateModelSet(), range, options.inner(), schematic);
        captureRules();
        captureModels(cache, view, renderer.worldRenderer, alternatives);
    }

    private void captureRules() {
        if (options.cull()) {
            if (Blocks.AIR.defaultBlockState().is(BlockTags.AIR)) air.add(Blocks.AIR);
            client.visitPalette(true, state -> {
                if (state.is(BlockTags.AIR)) air.add(state.getBlock());
            });
        }
        if (!options.ignored().isEmpty()) {
            var registry = new IgnoreBlockRegistry();
            client.visitPalette(false, state -> {
                if (registry.hasBlock(state.getBlock())) ignored.add(state.getBlock());
            });
        }
        if (options.different()) {
            schematic.visitPalette(false, this::captureGroup);
            client.visitPalette(false, this::captureGroup);
        }
    }

    private void captureGroup(BlockState state) {
        var tag = CachedTagUtils.matchReplaceableBlockTag(state).getLeft();
        if (tag != null) groups.put(state.getBlock(), tag.unwrapKey());
    }

    private void captureModels(BlockModelCacheSchematic cache, ChunkCacheSchematic view,
            IWorldSchematicRenderer renderer, OverlayModels<BlockState, BlockStateModel> alternatives) {
        var tinted = Collections.newSetFromMap(new IdentityHashMap<BlockState, Boolean>());
        boolean reducedSides = options.sides() && options.reduced() && !options.colors().isEmpty();
        boolean missingModels = options.colors().containsKey(OverlayType.MISSING)
                && ((options.sides() && options.modelSides()) || (options.outlines() && options.modelOutline()));
        // Reduced sides also ask for the schematic air model at an extra client block, even in empty sections.
        if (reducedSides && options.colors().containsKey(OverlayType.EXTRA)) {
            var airState = Blocks.AIR.defaultBlockState();
            captureOverlay(renderer, alternatives, airState, renderer.getModelForState(airState));
        }
        schematic.visitPalette(true, state -> {
            if (models.containsKey(state) || overlayModels.containsKey(state)) return;
            if (state.isAir()) {
                if (reducedSides && options.colors().containsKey(OverlayType.EXTRA)) {
                    captureOverlay(renderer, alternatives, state, renderer.getModelForState(state));
                }
                return;
            }
            boolean block = state.getRenderShape() == RenderShape.MODEL;
            if (block || reducedSides) {
                BlockStateModel model = supported(cache.fetchBlockStateModel(state));
                if (block) models.put(state, model);
                if (reducedSides || missingModels) captureOverlay(renderer, alternatives, state, model);
            }
            if (!cache.blockColors().getTintSources(state).isEmpty()
                    || (options.fluids() && !state.getFluidState().isEmpty())) tinted.add(state);
        });
        if (tinted.isEmpty()) return;
        for (var box : boxes) {
            for (BlockPos pos : BlockPos.betweenClosed(box.getMinCorner(), box.getMaxCorner())) {
                BlockState state = schematic.getBlockState(pos);
                if (tinted.contains(state)) captureTint(cache, view, state, pos);
            }
        }
    }

    private void captureOverlay(IWorldSchematicRenderer renderer, OverlayModels<BlockState, BlockStateModel> alternatives,
            BlockState state, BlockStateModel primary) {
        var model = alternatives.select(state, primary, ColumnInput::hasParts,
                s -> renderer.getModelForState(renderer.getFallbackState(s)),
                s -> renderer.getModelForState(s.getBlock().defaultBlockState()));
        overlayModels.put(state, supported(model));
    }

    private static boolean hasParts(BlockStateModel model) {
        if (model instanceof SingleVariant) return true;
        var parts = new ArrayList<BlockStateModelPart>();
        model.collectParts(new SingleThreadedRandomSource(0), parts);
        return !parts.isEmpty();
    }

    private static BlockStateModel supported(BlockStateModel model) {
        if (model != null && !(model instanceof SingleVariant || model instanceof MultiPartModel
                || model instanceof WeightedVariants)) {
            throw new UnsupportedOperationException("Custom block model " + model.getClass().getName());
        }
        return model;
    }

    private void captureTint(BlockModelCacheSchematic cache, ChunkCacheSchematic view, BlockState state, BlockPos pos) {
        var sources = cache.blockColors().getTintSources(state);
        if (!sources.isEmpty()) {
            int[] values = new int[sources.size()];
            for (int i = 0; i < values.length; i++) values[i] = sources.get(i).colorInWorld(state, view, pos);
            tints.put(schematic.localIndex(pos), values);
        }
        if (options.fluids() && !state.getFluidState().isEmpty()) {
            var tint = cache.fluidStateModelSet().get(state.getFluidState()).tintSource();
            if (tint != null) fluids.capture(pos, tint.colorInWorld(state, view, pos));
        }
    }
}
