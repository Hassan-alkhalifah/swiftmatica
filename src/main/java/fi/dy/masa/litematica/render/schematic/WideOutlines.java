// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import com.mojang.blaze3d.vertex.BufferBuilder;
import fi.dy.masa.litematica.config.Configs.Visuals;
import fi.dy.masa.litematica.render.RenderUtils;
import fi.dy.masa.malilib.util.data.Color4f;
import java.util.List;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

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
    public void quads(BlockPos pos, List<BakedQuad> quads, Color4f color, float width, BufferBuilder buffer) {
        RenderUtils.renderDebugModelQuadFakeOutlines(pos, buffer, color, width, quads);
    }

    @Override
    public void box(BlockPos pos, Color4f color, float width, BufferBuilder buffer) {
        fi.dy.masa.malilib.render.RenderUtils.drawBlockBoundingBoxOutlinesBatchedFakeLines(pos, color, 0, width, buffer);
    }
}
