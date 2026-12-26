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
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import swiftmatica.mesh.FaceMerger;
import swiftmatica.mesh.OutlineMerger;

/** Mirrors the VBO overlay branches without consulting live config, hotkeys, or renderer caches. */
final class OverlayBuilder {
    private static final Direction[] FACES = Direction.values();
    /** The corners of a whole block, turned the way Litematica turns them. */
    private static final float[][] BLOCK_SIDES = {
        {1, 0, 1, 0, 0, 1, 0, 0, 0, 1, 0, 0}, {0, 1, 1, 1, 1, 1, 1, 1, 0, 0, 1, 0},
        {1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1, 0}, {0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1},
        {0, 0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0}, {1, 0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1}};
    private final ColumnInput input;
    private final MeshOptions options;
    private final ColumnMesh output;
    private final SingleThreadedRandomSource random = new SingleThreadedRandomSource(0);
    private final List<BlockStateModelPart> parts = new ArrayList<>();
    private final BlockPos.MutableBlockPos relative = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
    private final float[] corners = new float[12];
    private OutlineMerger lines;
    private FaceMerger faces;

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
        if (options.mergeFaces()) {
            mergedSides(state, color.intValue, model);
            return;
        }
        BufferBuilderSchematic buffer = output.overlay(OverlayRenderType.QUAD);
        if (options.reduced() && hasParts(state)) {
            if (!reducedSides(pos, state, type, color, model, buffer)) return;
        } else if (!options.reduced() && model && hasParts(state)) {
            RenderUtils.drawBlockModelQuadOverlayBatched(parts, state, relative, color, 0, buffer);
            return;
        }
        RenderUtils.drawBlockBoxBatchedQuads(relative, color, 0, buffer);
    }

    private void mergedSides(BlockState state, int color, boolean model) {
        if (faces == null) {
            var buffer = output.overlay(OverlayRenderType.QUAD);
            faces = new FaceMerger((x, y, z, argb) -> buffer.addVertex(x, y, z).setColor(argb));
        }
        if (model && hasParts(state)) {
            for (var part : parts) {
                for (var side : FACES) modelFaces(part.getQuads(side), color);
                modelFaces(part.getQuads(null), color);
            }
        } else {
            for (float[] side : BLOCK_SIDES) {
                for (int i = 0; i < 12; i++) corners[i] = side[i] + offset(i % 3);
                faces.face(corners, color);
            }
        }
    }

    private void modelFaces(List<BakedQuad> quads, int color) {
        for (var quad : quads) {
            for (int i = 0; i < 4; i++) {
                var corner = quad.position(i);
                corners[3 * i] = relative.getX() + corner.x();
                corners[3 * i + 1] = relative.getY() + corner.y();
                corners[3 * i + 2] = relative.getZ() + corner.z();
            }
            faces.face(corners, color);
        }
    }

    private int offset(int axis) {
        return axis == 0 ? relative.getX() : axis == 1 ? relative.getY() : relative.getZ();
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
        if (options.reduced() && !model) {
            var buffer = output.overlay(OverlayRenderType.FAKE_OUTLINE);
            for (var axis : PositionUtils.AXES_ALL) {
                for (int corner = 0; corner < 4; corner++) {
                    if (ownsEdge(pos, PositionUtils.getEdgeNeighborOffsets(axis, corner))) {
                        RenderUtils.drawBlockBoxEdgeBatchedFakeLines(relative, axis, corner, color, options.width(), buffer);
                    }
                }
            }
            return;
        }
        if (lines == null) lines = createMerger();
        int opaque = color.intValue | 0xff000000;
        if (model && (!options.reduced() || !state.canOcclude()) && hasParts(state)) {
            for (var part : parts) {
                for (var side : FACES) modelOutlines(part.getQuads(side), opaque);
                modelOutlines(part.getQuads(null), opaque);
            }
        } else {
            lines.box(relative.getX(), relative.getY(), relative.getZ(), opaque, options.width());
        }
    }

    private OutlineMerger createMerger() {
        var buffer = output.overlay(OverlayRenderType.FAKE_OUTLINE);
        return new OutlineMerger(options.reduced() || !options.mergeOutlines(), (x, y, z, u, v, w, argb, width, nx, ny, nz) -> {
            buffer.addVertex(x, y, z).setColor(argb).setNormal(nx, ny, nz).setLineWidth(width);
            buffer.addVertex(u, v, w).setColor(argb).setNormal(nx, ny, nz).setLineWidth(width);
        });
    }

    private void modelOutlines(List<BakedQuad> quads, int color) {
        for (var quad : quads) {
            var first = quad.position(0);
            var start = first;
            for (int i = 1; i <= 4; i++) {
                var end = i == 4 ? first : quad.position(i);
                lines.modelEdge(relative.getX(), relative.getY(), relative.getZ(),
                        start.x(), start.y(), start.z(), end.x(), end.y(), end.z(), color, options.width());
                start = end;
            }
        }
    }

    void finish() {
        if (lines != null) lines.finish();
        if (faces != null) faces.finish();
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
