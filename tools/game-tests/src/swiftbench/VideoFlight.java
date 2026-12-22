package swiftbench;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.data.SchematicHolder;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

/** The same camera flight in every run, for recording a video: the build is loaded on the way, like with Litematica's Load button. */
final class VideoFlight {
    static final boolean ON = Boolean.getBoolean("swiftbench.video");
    static final double SECONDS = 24, LOAD_AT = 3;
    private static final BlockPos ORIGIN = new BlockPos(8, -60, 8);
    /** Second, x, y, z, yaw, pitch. Outside first, then a cut into the storage hall. */
    private static final double[][] OUTSIDE = {{0, -44, -34, -40, -70, 4}, {5, -36, -32, -42, -54, 2}, {11, -22, -36, -36, -42, -2}};
    private static final double[][] INSIDE = {{11, 8, -53, 8, -46, -12}, {16, 11, -51, 11, -40, -14}, {20, 14, -49, 15, -28, -16}, {24, 15, -48, 17, -44, -14}};
    private static long start;
    private static boolean loaded;

    private VideoFlight() {
    }

    static void prepare(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            for (String c : new String[] {"gamemode spectator @a", "time set noon", "weather clear", "kill @e[type=!player]", "gamerule spawn_mobs false"}) {
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), c);
            }
        });
    }

    /** Returns true when the flight is over. */
    static boolean frame(Minecraft mc) {
        if (start == 0) {
            start = System.nanoTime();
            SwiftBench.LOG.info("SWIFTBENCH VIDEO START");
        }
        double sec = (System.nanoTime() - start) / 1e9;
        if (!loaded && sec > LOAD_AT) {
            loaded = true;
            load();
        }
        fly(mc, Math.min(sec, SECONDS));
        return sec > SECONDS + 1;
    }

    private static void fly(Minecraft mc, double sec) {
        double[][] path = sec < INSIDE[0][0] ? OUTSIDE : INSIDE;
        int i = 0;
        while (i < path.length - 2 && sec >= path[i + 1][0]) i++;
        double t = (sec - path[i][0]) / (path[i + 1][0] - path[i][0]);
        double[] p = new double[6];
        for (int k = 1; k < 6; k++) {
            p[k] = Mth.catmullrom((float) t, (float) path[Math.max(0, i - 1)][k], (float) path[i][k], (float) path[i + 1][k], (float) path[Math.min(path.length - 1, i + 2)][k]);
        }
        mc.player.snapTo(p[1], p[2], p[3], (float) p[4], (float) p[5]);
    }

    private static void load() {
        LitematicaSchematic schematic = LitematicaSchematic.createFromFile(DataManager.getSchematicsBaseDirectory(), "Autostorage.litematic");
        SchematicHolder.getInstance().addSchematic(schematic, true);
        SchematicPlacement placement = SchematicPlacement.createFor(schematic, ORIGIN, "bench", true, true);
        DataManager.getSchematicPlacementManager().addSchematicPlacement(placement, true);
        DataManager.getSchematicPlacementManager().setSelectedSchematicPlacement(placement);
    }
}
