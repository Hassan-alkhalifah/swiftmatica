// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import fi.dy.masa.litematica.render.schematic.block.SchematicQuadInstance;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import net.minecraft.world.phys.Vec3;

final class ColumnBuilder {
    private static final Direction[] FACES = Direction.values();
    private final ColumnInput input;
    private final ColumnMesh output;
    private final OverlayBuilder overlays;
    private final VisGraph visibility = new VisGraph();
    private final SingleThreadedRandomSource random = new SingleThreadedRandomSource(0);
    private final List<BlockStateModelPart> parts = new ArrayList<>();
    private final SchematicQuadInstance instance = new SchematicQuadInstance();

    ColumnBuilder(ColumnInput input, ColumnMesh output) {
        this.input = input;
        this.output = output;
        overlays = new OverlayBuilder(input, output);
    }

    void build(BooleanSupplier cancelled) {
        int count = 0;
        for (var box : input.boxes) {
            for (var pos : BlockPos.betweenClosed(box.getMinCorner(), box.getMaxCorner())) {
                if ((count++ & 255) == 0 && cancelled.getAsBoolean()) return;
                buildBlock(pos);
            }
        }
        overlays.finish();
        output.finish(input, visibility);
    }

    private void buildBlock(BlockPos pos) {
        BlockState state = input.schematic.getBlockState(pos);
        BlockState actual = input.client.getBlockState(pos);
        if (state.isAir() && actual.isAir()) return;
        boolean missing = false;
        if (actual.isAir() || (state != actual && input.options.collide())) {
            if (state.isSolidRender()) visibility.setOpaque(pos);
            if (state.hasBlockEntity()) output.entities.add(pos.immutable());
            var fluid = state.getFluidState();
            if (!fluid.isEmpty() && input.options.fluids()) {
                input.fluids.setYOffset((pos.getY() & ~15) - input.origin.getY());
                input.fluids.tesselateSchematic(input.schematic, pos, output::blocks, state, fluid);
            }
            if (state.getRenderShape() == RenderShape.MODEL) {
                model(state, pos);
                missing = actual.isAir();
            }
        }
        if (!input.options.colors().isEmpty()) overlays.draw(pos, state, actual, missing);
    }

    private void model(BlockState state, BlockPos pos) {
        var model = input.models.get(state);
        if (model == null) return;
        parts.clear();
        random.setSeed(state.getSeed(pos));
        model.collectParts(random, parts);
        if (parts.isEmpty()) return;

        boolean smooth = state.getLightEmission() == 0 && parts.getFirst().useAmbientOcclusion();
        Vec3 offset = state.getOffset(pos).add(pos.getX() & 15, pos.getY() - input.origin.getY(), pos.getZ() & 15);
        int[] colors = input.tints.get(input.schematic.localIndex(pos));
        int checked = 0, visible = 0;
        for (var part : parts) {
            for (var side : FACES) {
                int bit = 1 << side.ordinal();
                var quads = part.getQuads(side);
                if (quads.isEmpty()) continue;
                BlockPos adjacent = pos.relative(side);
                if ((checked & bit) == 0) {
                    checked |= bit;
                    if (input.options.inner() || input.range.isPositionAtRenderEdgeOnSide(pos, side)
                            || Block.shouldRenderFace(state, input.schematic.getBlockState(adjacent), side)) {
                        visible |= bit;
                    }
                }
                if ((visible & bit) != 0) {
                    int light = smooth ? -1 : input.ao.getLight(input.schematic, state, adjacent);
                    emit(quads, state, pos, offset, colors, smooth, light);
                }
            }
            emit(part.getQuads(null), state, pos, offset, colors, smooth, -1);
        }
    }

    private void emit(List<BakedQuad> quads, BlockState state, BlockPos pos, Vec3 offset,
            int[] colors, boolean smooth, int light) {
        for (var quad : quads) {
            instance.setColor(-1);
            if (smooth) input.ao.prepareSmooth(input.schematic, state, pos, quad, instance);
            else input.ao.prepareFlat(input.schematic, state, pos, light, quad, instance);
            int tint = quad.materialInfo().tintIndex();
            if (colors != null && tint >= 0 && tint < colors.length && colors[tint] != -1) {
                instance.multiplyColor(colors[tint]);
            }
            var layer = input.options.translucent() ? ChunkSectionLayer.TRANSLUCENT : quad.materialInfo().layer();
            output.blocks(layer).putBlockBakedQuad((float) offset.x, (float) offset.y, (float) offset.z, quad, instance);
        }
    }
}
