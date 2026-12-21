// SPDX-License-Identifier: LGPL-3.0-only
// Test code that runs inside Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import fi.dy.masa.litematica.render.LitematicaRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import swiftmatica.mixin.MeshWorldAccess;

/** Changes a real block inside the build every few ticks and watches how often its column's picture is renewed. */
public final class EditStress {
    public static final boolean ON = Boolean.getBoolean("swiftbench.stress");
    private static final Logger LOG = LoggerFactory.getLogger("SWIFTBENCH");
    private static final int[] EVERY = {1, 2, 4, 10};
    private static final int TICKS = 120;
    private static final BlockPos AT = new BlockPos(20, -57, 20);
    private static int tick, edits, renewed;
    private static long lastChange, longest, editAt, delaySum, delays;
    private static Object shown;

    private static ChunkRendererSchematicVbo column() {
        var world = LitematicaRenderer.getInstance().getWorldRenderer();
        return ((MeshWorldAccess) world).swiftmatica$columns().chunkRenderers.get(new ChunkPos(AT.getX() >> 4, AT.getZ() >> 4).pack());
    }

    /** @return true when finished */
    public static boolean tick(Minecraft mc) {
        int phase = tick / TICKS, in = tick % TICKS;
        if (phase == EVERY.length) return true;
        if (in == 0) { edits = renewed = 0; longest = delaySum = delays = 0; lastChange = System.nanoTime(); editAt = 0; }
        // The last second has no edits, so the final picture must settle.
        if (in < TICKS - 20 && in % EVERY[phase] == 0) {
            int n = edits++;
            var server = mc.getSingleplayerServer();
            if (editAt == 0) editAt = System.nanoTime();
            server.execute(() -> server.overworld().setBlock(AT, (n % 2 == 0 ? Blocks.STONE : Blocks.DIRT).defaultBlockState(), 2));
        }
        if (in == TICKS - 1) {
            LOG.info(String.format("SWIFTBENCH stress edit every %d ticks: edits=%d renewed=%d longestWait=%.0f ms, average edit-to-picture=%.0f ms", EVERY[phase], edits, renewed, longest / 1e6, delaySum / 1e6 / Math.max(1, delays)));
        }
        tick++;
        return false;
    }

    public static void frame() {
        var column = column();
        if (column == null || tick % TICKS >= TICKS - 1) return;
        Object now = column.chunkRenderData;
        long time = System.nanoTime();
        if (now != shown) {
            shown = now;
            renewed++;
            if (editAt != 0) { delaySum += time - editAt; delays++; editAt = 0; }
            lastChange = time;
        }
        if (tick % TICKS > 10 && tick % TICKS < TICKS - 20) longest = Math.max(longest, time - lastChange);
    }
}
