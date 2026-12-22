// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import fi.dy.masa.litematica.render.schematic.block.FluidModelRendererSchematic;
import fi.dy.masa.malilib.util.position.LayerRange;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import net.minecraft.core.BlockPos;

/** Only these instances use captured face rules in the fluid mixin. */
public final class SnapshotFluids extends FluidModelRendererSchematic {
    public final LayerRange range;
    public final boolean inner;
    private final FrozenRegion region;
    private int[] colors;

    SnapshotFluids(FluidStateModelSet fluids, LayerRange range, boolean inner, FrozenRegion region) {
        super(fluids);
        this.range = range;
        this.inner = inner;
        this.region = region;
    }

    void capture(BlockPos pos, int color) {
        if (colors == null) colors = new int[region.getHeight() * 256];
        colors[region.localIndex(pos)] = color;
    }

    public int tint(BlockPos pos) {
        return colors[region.localIndex(pos)];
    }
}
