package swiftbench;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import swiftmatica.FastLoadConfig;

/** Photographs every view twice the old way and once with kept models, for a pixel comparison afterwards. */
final class PictureCheck {
    static final boolean ON = Boolean.getBoolean("swiftbench.pic");
    private static final String[] SHOTS = {"offA", "offB", "on"};
    private static final int VIEWS = 16;
    private static final float[] PITCHES = {0f, 35f, -30f, 75f};
    /** Switching between the old and the new way builds every column again. With too little time, one that was never drawn before is still missing. */
    private static final double SECONDS_PER_SHOT = Double.parseDouble(System.getProperty("swiftbench.shotSeconds", "0.4"));
    private static int taken = -1;
    private static boolean prepared;

    static boolean showsKept() { return taken >= 0 && taken % SHOTS.length == 1; }

    private static java.util.List<Tour.Stop> stops = java.util.List.of();
    private static int views = VIEWS;

    static double seconds() { return (Tour.SCENE.equals("level") ? 10 : 24) * SHOTS.length * SECONDS_PER_SHOT + 1; }

    static void frame(Minecraft mc, double sec, float startYaw) {
        if (!prepared) {
            prepared = true;
            if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
            stops = Tour.stops();
            if (!Tour.SCENE.equals("far")) views = Math.min(24, stops.size());
            SwiftBench.LOG.info("SWIFTBENCH stops {}", stops.stream().map(Tour.Stop::name).toList());
            var server = mc.getSingleplayerServer();
            if (!stops.isEmpty()) server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "gamemode spectator @a"));
            if (FLIP.equals("none")) {
                // Two runs are compared, so nothing may be in a different place by chance.
                mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
                for (String command : new String[] {"gamerule spawn_mobs false", "time set noon"}) {
                    server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
                }
                // The kill command would leave them standing, because dying takes time and time stops below.
                server.execute(() -> {
                    var animals = new java.util.ArrayList<net.minecraft.world.entity.Entity>();
                    server.overworld().getAllEntities().forEach(animals::add);
                    animals.stream().filter(entity -> !(entity instanceof net.minecraft.world.entity.player.Player)).forEach(net.minecraft.world.entity.Entity::discard);
                });
            }
            server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tick freeze"));
        }
        int step = (int) (sec / SECONDS_PER_SHOT);
        if (step >= views * SHOTS.length) return;
        int view = step / SHOTS.length, shot = step % SHOTS.length;
        set(shot == 2);
        if (stops.isEmpty()) {
            mc.player.setYRot(startYaw + 162f + view * 45f);
            mc.player.setXRot(PITCHES[view / 4]);
        } else {
            Tour.Stop stop = stops.get(view);
            var look = stop.target().subtract(stop.eye());
            mc.player.setDeltaMovement(0, 0, 0);
            mc.player.setPos(stop.eye().x, stop.eye().y - mc.player.getEyeHeight(), stop.eye().z);
            mc.player.setOldPosAndRot();
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(look.y, look.horizontalDistance())));
            mc.player.setOldPosAndRot();
        }
        if (step != taken && sec - step * SECONDS_PER_SHOT > SECONDS_PER_SHOT * 0.75) {
            taken = step;
            Path file = mc.gameDirectory.toPath().resolve("pics").resolve(String.format("v%02d-%s.png", view, SHOTS[shot]));
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
        }
    }

    static void save(NativeImage image, Path file) {
        try (image) {
            Files.createDirectories(file.getParent());
            image.writeToFile(file);
        } catch (IOException e) {
            SwiftBench.LOG.error("SWIFTBENCH picture", e);
        }
    }

    /** Which settings change between the old and the new way: keepModels, optimizeDrawing, both or none. */
    private static final String FLIP = System.getProperty("swiftbench.flip", "keepModels");

    static void set(boolean on) {
        if (FLIP.equals("none")) return;
        try {
            Field f = Class.forName("swiftmatica.Swiftmatica").getDeclaredField("config");
            f.setAccessible(true);
            FastLoadConfig c = (FastLoadConfig) f.get(null);
            boolean keep = FLIP.equals("optimizeDrawing") ? c.keepModels() : on;
            boolean optimize = FLIP.equals("keepModels") ? c.optimizeDrawing() : on;
            if (c.keepModels() != keep || c.optimizeDrawing() != optimize) {
                f.set(null, new FastLoadConfig(c.upgradeOldSchematics(), c.keepBackups(), c.scanIntervalSeconds(), c.renderBudgetMs(), optimize, keep, c.backgroundMeshing(), c.backgroundLoading()));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
