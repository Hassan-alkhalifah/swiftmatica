// SPDX-License-Identifier: LGPL-3.0-only
// Test code that runs inside Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import fi.dy.masa.litematica.render.LitematicaRenderer;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import swiftmatica.mixin.MeshWorldAccess;

/** Writes down when the picture, the schematic blocks or the real blocks of a column are replaced, to find late or missing updates. */
public final class ColumnLog {
    public static final boolean ON = Boolean.getBoolean("swiftbench.columns");
    private static final double FROM = Double.parseDouble(System.getProperty("swiftbench.columnsFrom", "0"));
    private static final Logger LOG = LoggerFactory.getLogger("SWIFTBENCH");
    private static final Map<Long, Object[]> SEEN = new HashMap<>();

    private ColumnLog() {
    }

    public static void frame(double sec) {
        var mc = Minecraft.getInstance();
        var world = LitematicaRenderer.getInstance().getWorldRenderer();
        var columns = ((MeshWorldAccess) world).swiftmatica$columns();
        if (columns == null || mc.level == null) return;
        for (var column : columns.chunkRenderers.values()) {
            ChunkPos pos = column.getChunkPos();
            Object[] now = {column.chunkRenderData, column.world.getChunkSource().getChunkIfExists(pos.x(), pos.z()),
                    mc.level.getChunk(pos.x(), pos.z()), column.needsUpdate(), columns.pendingChunks.containsKey(pos.pack())};
            Object[] before = SEEN.put(pos.pack(), now);
            if (sec < FROM) continue;
            StringBuilder what = new StringBuilder();
            String[] names = {"picture", "schematic", "world", "needsUpdate", "pending"};
            for (int i = 0; i < now.length; i++) {
                boolean same = before != null && (i < 3 ? before[i] == now[i] : before[i].equals(now[i]));
                if (!same) what.append(' ').append(names[i]).append(i < 3 ? "" : "=" + now[i]);
            }
            if (!what.isEmpty()) LOG.info(String.format("SWIFTBENCH column %.2fs [%d,%d]%s | %s", sec, pos.x(), pos.z(), what, sizes(column)));
        }
    }

    /** Which blocks the build wants in its lowest layer and which are really there. */
    private static String ground(ChunkRendererSchematicVbo column, ChunkPos pos) {
        var level = Minecraft.getInstance().level;
        Map<String, Integer> pairs = new java.util.TreeMap<>();
        for (int i = 0; i < 256; i++) {
            var at = new net.minecraft.core.BlockPos(pos.getMinBlockX() + (i & 15), -61, pos.getMinBlockZ() + (i >> 4));
            pairs.merge(name(column.world.getBlockState(at)) + " on " + name(level.getBlockState(at)), 1, Integer::sum);
        }
        return " " + pairs;
    }

    private static String name(net.minecraft.world.level.block.state.BlockState state) {
        return state.toString().replaceAll("Block\\{minecraft:|\\}", "");
    }

    private static String sizes(ChunkRendererSchematicVbo column) {
        StringBuilder out = new StringBuilder("overlay=").append(column.hasOverlay());
        for (var type : ChunkRenderLayers.TYPES) out.append(' ').append(type).append('=').append(!column.chunkRenderData.isOverlayTypeEmpty(type));
        ChunkPos pos = column.getChunkPos();
        return out.append(ground(column, pos)).toString();
    }
}
