// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import com.mojang.blaze3d.vertex.BufferBuilder;
import fi.dy.masa.litematica.config.Configs.Visuals;
import fi.dy.masa.litematica.render.RenderUtils;
import fi.dy.masa.malilib.util.data.Color4f;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import swiftmatica.mesh.OutlineMerger;

/** For Litematica 0.29.2 and newer. Older ones have none of these methods, so this must stay the only class that uses them. */
final class WideOutlines implements OutlineStyle {
    @Override
    public OverlayRenderType type() {
        return OverlayRenderType.FAKE_OUTLINE;
    }

    @Override
    public float width(boolean through) {
        return through ? Visuals.SCHEMATIC_OVERLAY_OUTLINE_WIDTH_THROUGH.getFloatValue()
                : Visuals.SCHEMATIC_OVERLAY_OUTLINE_WIDTH.getFloatValue();
    }

    @Override
    public void edge(BlockPos pos, Direction.Axis axis, int corner, Color4f color, float width, BufferBuilder buffer) {
        RenderUtils.drawBlockBoxEdgeBatchedFakeLines(pos, axis, corner, color, width, buffer);
    }

    @Override
    public OutlineMerger.Sink lines(BufferBuilder buffer) {
        return (x, y, z, u, v, w, argb, width, nx, ny, nz) -> {
            buffer.addVertex(x, y, z).setColor(argb).setNormal(nx, ny, nz).setLineWidth(width);
            buffer.addVertex(u, v, w).setColor(argb).setNormal(nx, ny, nz).setLineWidth(width);
        };
    }
}
