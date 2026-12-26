// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import fi.dy.masa.litematica.config.Configs.Generic;
import fi.dy.masa.litematica.config.Configs.Visuals;
import fi.dy.masa.litematica.config.Hotkeys;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.util.OverlayType;
import fi.dy.masa.malilib.util.data.Color4f;
import fi.dy.masa.malilib.util.position.LayerRange;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import swiftmatica.draw.OnePassDrawing;

record MeshOptions(Direction.Axis axis, int min, int max, boolean translucent, boolean inner,
        boolean resort, boolean collide, boolean fluids, boolean modernAO, int fakeLight,
        boolean ignoreFluids, boolean ignoreAge, boolean different, List<String> ignored,
        boolean cull, boolean sides, boolean outlines, boolean reduced, boolean modelSides,
        boolean modelOutline, float width, Map<OverlayType, Color4f> colors, boolean mergeOutlines) {

    /**
     * Where corners of small faces touch the edge of a joined one, rounding can leave a pixel with a layer too few or too many.
     * That is only invisible under an outline, so every edge of every face needs one that is at least a pixel wide.
     */
    boolean mergeFaces() {
        return mergeOutlines && outlines && width >= 1 && !reduced && (modelSides || !modelOutline);
    }

    static MeshOptions capture() {
        LayerRange range = DataManager.getRenderLayerRange();
        boolean translucent = Visuals.RENDER_BLOCKS_AS_TRANSLUCENT.getBooleanValue();
        boolean through = Visuals.SCHEMATIC_OVERLAY_RENDER_THROUGH.getBooleanValue()
                || Hotkeys.RENDER_OVERLAY_THROUGH_BLOCKS.getKeybind().isKeybindHeld();
        var colors = new EnumMap<OverlayType, Color4f>(OverlayType.class);
        if (Visuals.ENABLE_SCHEMATIC_OVERLAY.getBooleanValue()) {
            for (var type : OverlayType.values()) {
                Color4f color = ChunkRendererSchematicVbo.getOverlayColor(type);
                if (color != null) colors.put(type, color);
            }
        }
        return new MeshOptions(range.getAxis(), range.getMinLayerBoundary(), range.getMaxLayerBoundary(),
                translucent, translucent && Visuals.RENDER_TRANSLUCENT_INNER_SIDES.getBooleanValue(),
                Visuals.RENDER_ENABLE_TRANSLUCENT_RESORTING.getBooleanValue(),
                Visuals.RENDER_COLLIDING_SCHEMATIC_BLOCKS.getBooleanValue(),
                Visuals.ENABLE_SCHEMATIC_FLUIDS.getBooleanValue(), Visuals.RENDER_AO_MODERN_ENABLE.getBooleanValue(),
                Visuals.ENABLE_SCHEMATIC_FAKE_LIGHTING.getBooleanValue() ? Visuals.RENDER_FAKE_LIGHTING_LEVEL.getIntegerValue() : -1,
                Visuals.IGNORE_EXISTING_FLUIDS.getBooleanValue(), Visuals.IGNORE_CROP_AGE.getBooleanValue(),
                Generic.ENABLE_DIFFERENT_BLOCKS.getBooleanValue(),
                Visuals.IGNORE_EXISTING_BLOCKS.getBooleanValue() ? List.copyOf(Visuals.IGNORABLE_EXISTING_BLOCKS.getStrings()) : List.of(),
                Visuals.ENABLE_SCHEMATIC_OVERLAY_CULLING.getBooleanValue(), Visuals.SCHEMATIC_OVERLAY_ENABLE_SIDES.getBooleanValue(),
                Visuals.SCHEMATIC_OVERLAY_ENABLE_OUTLINES.getBooleanValue(), Visuals.OVERLAY_REDUCED_INNER_SIDES.getBooleanValue(),
                Visuals.SCHEMATIC_OVERLAY_MODEL_SIDES.getBooleanValue(), Visuals.SCHEMATIC_OVERLAY_MODEL_OUTLINE.getBooleanValue(),
                through ? Visuals.SCHEMATIC_OVERLAY_OUTLINE_WIDTH_THROUGH.getFloatValue()
                        : Visuals.SCHEMATIC_OVERLAY_OUTLINE_WIDTH.getFloatValue(), Map.copyOf(colors),
                // Merged outlines need the shader that comes with drawing in one pass.
                OnePassDrawing.usable());
    }
}
