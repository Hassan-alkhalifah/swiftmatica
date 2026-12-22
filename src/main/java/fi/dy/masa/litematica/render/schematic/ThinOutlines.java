// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import com.mojang.blaze3d.vertex.BufferBuilder;
import fi.dy.masa.litematica.render.RenderUtils;
import fi.dy.masa.malilib.util.data.Color4f;
import java.util.List;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** For Litematica 0.29.1. It passes a width of 1 here and ignores the width settings. 0.29.2 still has the methods, but unused. */
@SuppressWarnings({"deprecation", "removal"})
final class ThinOutlines implements OutlineStyle {
    private final OverlayRenderType type = OverlayRenderType.valueOf("OUTLINE");

    @Override
    public OverlayRenderType type() {
        return type;
    }

    @Override
    public float width(boolean through) {
        return 1;
    }

    @Override
    public void edge(BlockPos pos, Direction.Axis axis, int corner, Color4f color, float width, BufferBuilder buffer) {
        RenderUtils.drawBlockBoxEdgeBatchedDebugLines(pos, axis, corner, color, width, buffer);
    }

    @Override
    public void quads(BlockPos pos, List<BakedQuad> quads, Color4f color, float width, BufferBuilder buffer) {
        RenderUtils.renderDebugModelQuadOutlines(pos, buffer, color, width, quads);
    }

    @Override
    public void box(BlockPos pos, Color4f color, float width, BufferBuilder buffer) {
        RenderUtils.drawBlockBoundingBoxOutlinesBatchedDebugLines(pos, color, 0, width, buffer);
    }
}
