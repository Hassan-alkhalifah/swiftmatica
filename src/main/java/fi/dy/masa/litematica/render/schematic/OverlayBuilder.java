// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import fi.dy.masa.litematica.render.RenderUtils;
import fi.dy.masa.litematica.render.schematic.buffers.BufferBuilderSchematic;
import fi.dy.masa.litematica.util.BlockUtils;
import fi.dy.masa.litematica.util.OverlayType;
import fi.dy.masa.litematica.util.PositionUtils;
import fi.dy.masa.malilib.util.data.Color4f;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;

/** Mirrors the VBO overlay branches without consulting live config, hotkeys, or renderer caches. */
final class OverlayBuilder {
    private static final Direction[] FACES = Direction.values();
    private final ColumnInput input;
    private final MeshOptions options;
    private final ColumnMesh output;
    private final SingleThreadedRandomSource random = new SingleThreadedRandomSource(0);
    private final List<BlockStateModelPart> parts = new ArrayList<>();
    private final BlockPos.MutableBlockPos relative = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();

    OverlayBuilder(ColumnInput input, ColumnMesh output) {
        this.input = input;
        this.options = input.options;
        this.output = output;
    }

    void draw(BlockPos pos, BlockState state, BlockState actual, boolean missing) {
        OverlayType type = classify(state, actual);
        Color4f color = options.colors().get(type);
        if (color == null || hidden(pos, state, actual)) return;
        relative.set(pos.getX() & 15, pos.getY() - input.origin.getY(), pos.getZ() & 15);
        if (options.sides()) sides(pos, state, type, color, missing && options.modelSides());
        if (options.outlines()) outlines(pos, state, color, missing && options.modelOutline());
    }

    @SuppressWarnings("deprecation")
    private OverlayType classify(BlockState state, BlockState actual) {
        if (state == actual) return OverlayType.NONE;
        boolean empty = actual.isAir() || (options.ignoreFluids() && actual.liquid());
        if (state.isAir()) {
            return empty || input.ignored.contains(actual.getBlock()) ? OverlayType.NONE : OverlayType.EXTRA;
        }
        if (empty) return OverlayType.MISSING;
        if (state.getBlock() != actual.getBlock()) {
            var group = input.groups.get(state.getBlock());
            if (group == null || !group.equals(input.groups.get(actual.getBlock()))) return OverlayType.WRONG_BLOCK;
            return fi.dy.masa.malilib.util.game.BlockUtils.matchPropertiesOnly(state, actual)
                    ? OverlayType.DIFF_BLOCK : OverlayType.WRONG_STATE;
        }
        return options.ignoreAge() && BlockUtils.areStatesEqualIgnoringAge(state, actual)
                ? OverlayType.NONE : OverlayType.WRONG_STATE;
    }

    private boolean hidden(BlockPos pos, BlockState state, BlockState actual) {
        if (!options.fluids() && !state.getFluidState().isEmpty()) return true;
        if (options.inner() || !options.cull() || !input.air.contains(actual.getBlock())) return false;
        for (var side : FACES) {
            neighbor.setWithOffset(pos, side);
            if (input.range.isPositionAtRenderEdgeOnSide(pos, side)
                    || Block.shouldRenderFace(state, input.schematic.getBlockState(neighbor), side)) return false;
        }
        return true;
    }

    private boolean hasParts(BlockState state) {
        parts.clear();
        var model = input.overlayModels.get(state);
        if (model != null) model.collectParts(random, parts);
        return RenderUtils.hasQuads(parts);
    }

    private void sides(BlockPos pos, BlockState state, OverlayType type, Color4f color, boolean model) {
        BufferBuilderSchematic buffer = output.overlay(OverlayRenderType.QUAD);
        if (options.reduced() && hasParts(state)) {
            if (!reducedSides(pos, state, type, color, model, buffer)) return;
        } else if (!options.reduced() && model && hasParts(state)) {
            RenderUtils.drawBlockModelQuadOverlayBatched(parts, state, relative, color, 0, buffer);
            return;
        }
        RenderUtils.drawBlockBoxBatchedQuads(relative, color, 0, buffer);
    }

    private boolean reducedSides(BlockPos pos, BlockState state, OverlayType type, Color4f color,
            boolean model, BufferBuilderSchematic buffer) {
        var shape = state.getCollisionShape(input.schematic, pos);
        boolean box = false;
        for (var side : FACES) {
            neighbor.setWithOffset(pos, side);
            boolean higher = type.getRenderPriority() > adjacentPriority();
            if (model && (higher || !Block.isFaceFull(shape, side))) {
                for (var part : parts) {
                    RenderUtils.drawBlockModelQuadOverlayBatched(part, state, relative, side, color, 0, buffer);
                }
            } else if (higher) {
                RenderUtils.drawBlockBoxSideBatchedQuads(relative, side, color, 0, buffer);
            } else {
                box = true;
            }
        }
        return box;
    }

    private void outlines(BlockPos pos, BlockState state, Color4f color, boolean model) {
        BufferBuilderSchematic buffer = output.overlay(OverlayRenderType.FAKE_OUTLINE);
        if (options.reduced() && !model) {
            for (var axis : PositionUtils.AXES_ALL) {
                for (int corner = 0; corner < 4; corner++) {
                    if (ownsEdge(pos, PositionUtils.getEdgeNeighborOffsets(axis, corner))) {
                        RenderUtils.drawBlockBoxEdgeBatchedFakeLines(relative, axis, corner, color, options.width(), buffer);
                    }
                }
            }
            return;
        }
        Color4f opaque = color.withAlpha(1);
        if (model && (!options.reduced() || !state.canOcclude()) && hasParts(state)) {
            for (var part : parts) {
                for (var side : FACES) {
                    RenderUtils.renderDebugModelQuadFakeOutlines(relative, buffer, opaque, options.width(), part.getQuads(side));
                }
                RenderUtils.renderDebugModelQuadFakeOutlines(relative, buffer, opaque, options.width(), part.getQuads(null));
            }
        } else {
            fi.dy.masa.malilib.render.RenderUtils.drawBlockBoundingBoxOutlinesBatchedFakeLines(
                    relative, opaque, 0, options.width(), buffer);
        }
    }

    private boolean ownsEdge(BlockPos pos, Vec3i[] offsets) {
        int highest = 0;
        boolean draw = true;
        for (Vec3i delta : offsets) {
            neighbor.set(pos.getX() + delta.getX(), pos.getY() + delta.getY(), pos.getZ() + delta.getZ());
            int priority = adjacentPriority();
            if (priority > highest) {
                highest = priority;
                draw = true;
            }
            if (priority == highest && delta != offsets[0]
                    && delta.getX() <= 0 && delta.getY() <= 0 && delta.getZ() <= 0) draw = false;
        }
        return draw;
    }

    private int adjacentPriority() {
        return classify(input.schematic.getBlockState(neighbor), input.client.getBlockState(neighbor)).getRenderPriority();
    }
}
