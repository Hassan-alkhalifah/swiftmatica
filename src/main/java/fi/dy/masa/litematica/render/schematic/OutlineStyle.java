// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import com.mojang.blaze3d.vertex.BufferBuilder;
import fi.dy.masa.malilib.util.data.Color4f;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Litematica 0.29.2 replaced the thin overlay outlines by lines with a width. This draws whichever kind the installed one expects. */
interface OutlineStyle {
    OutlineStyle INSTALLED = Arrays.stream(OverlayRenderType.values()).anyMatch(type -> type.name().equals("FAKE_OUTLINE"))
            ? new WideOutlines() : new ThinOutlines();

    OverlayRenderType type();

    /** Reads Litematica's settings, so only for the render thread. */
    float width(boolean through);

    void edge(BlockPos pos, Direction.Axis axis, int corner, Color4f color, float width, BufferBuilder buffer);

    void quads(BlockPos pos, List<BakedQuad> quads, Color4f color, float width, BufferBuilder buffer);

    void box(BlockPos pos, Color4f color, float width, BufferBuilder buffer);
}
