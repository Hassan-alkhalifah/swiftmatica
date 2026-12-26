package swiftbench;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.data.SchematicHolder;
import fi.dy.masa.litematica.render.schematic.EditStress;
import fi.dy.masa.litematica.render.schematic.ColumnLog;
import fi.dy.masa.litematica.render.schematic.MeshCheck;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacementManager;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Test-only: loads a schematic like Litematica's Load button and records frame times around it. */
public final class SwiftBench implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("SWIFTBENCH");
    private static final int SETTLE_TICKS = PictureCheck.ON || Changes.ON || MeshCheck.ON || EditStress.ON ? 130 : 200;
    private static final long IDLE_NS = 5_000_000_000L;
    private static final long PIC_FROM = 6_000_000_000L;
    private static final long AFTER_NS = Changes.ON ? PIC_FROM + (long) (Changes.seconds() * 1e9) : PictureCheck.ON ? PIC_FROM + (long) (PictureCheck.seconds() * 1e9) : 20_000_000_000L;

    private static final List<long[]> frames = new ArrayList<>(); // {timestamp, delta}
    private static long lastFrame;
    private static long loadAt = -1;
    private static long idleFrom = -1;
    private static final int MAX_UPGRADE_TICKS = 500;
    private static int ticksInWorld, waitedForUpgrade;
    private static boolean done;
    private static float startYaw;
    private static final long PROFILE_FROM = Long.getLong("swiftbench.profileFromMs", 14500) * 1_000_000L;
    private static final long PROFILE_FOR = Long.getLong("swiftbench.profileForMs", 4000) * 1_000_000L;
    static BlockPos placedAt;
    private static Sampler sampler;
    private static boolean profiled;
    private static final float HEAVY_YAW = 320f;
    private static final StringBuilder pending = new StringBuilder();

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(ServerRun.ON ? ServerRun::tick : SwiftBench::tick);
    }

    public static void onFrame() {
        if (ServerRun.ON) {
            ServerRun.onFrame();
            return;
        }
        long now = System.nanoTime();
        if (QueueCheck.ON && loadAt > 0 && !done) QueueCheck.frame((now - loadAt) / 1e9, now - lastFrame);
        if (LoadClicks.ON) LoadClicks.frame(now - lastFrame);
        if (ColumnLog.ON && loadAt > 0 && !done) ColumnLog.frame((now - loadAt) / 1e9);
        if (lastFrame != 0 && idleFrom > 0 && !done) {
            frames.add(new long[] {now, now - lastFrame});
        }
        lastFrame = now;
        if (VideoFlight.ON && !done && ticksInWorld >= SETTLE_TICKS) {
            done = VideoFlight.frame(Minecraft.getInstance());
            if (done) LOG.info("SWIFTBENCH DONE");
            return;
        }
        if (AbCheck.ON && loadAt > 0 && !done && now - loadAt >= 12_000_000_000L) {
            AbCheck.frame(Minecraft.getInstance(), (now - loadAt) / 1e9, startYaw);
        }
        if (Look.ON && loadAt > 0 && !done) Look.frame(Minecraft.getInstance(), (now - loadAt) / 1e9);
        if (EditStress.ON && loadAt > 0 && !done && now - loadAt >= 5_000_000_000L) EditStress.frame();
        if (MeshCheck.ON && loadAt > 0 && !done && now - loadAt >= 5_000_000_000L && MeshCheck.frame(Minecraft.getInstance())) {
            LOG.info("SWIFTBENCH DONE");
            done = true;
        }
        if (Changes.ON && loadAt > 0 && !done && now - loadAt >= PIC_FROM) {
            Changes.frame(Minecraft.getInstance(), (now - loadAt - PIC_FROM) / 1e9, startYaw);
        }
        if (PictureCheck.ON && loadAt > 0 && !done && now - loadAt >= PIC_FROM) {
            PictureCheck.frame(Minecraft.getInstance(), (now - loadAt - PIC_FROM) / 1e9, startYaw);
        }
    }

    private static void tick(Minecraft mc) {
        if (done || mc.player == null) {
            return;
        }
        if (!LoadClicks.ON && ticksInWorld == SETTLE_TICKS - 101 && waitedForUpgrade < MAX_UPGRADE_TICKS && upgradeIsRunning()) {
            waitedForUpgrade++;
            return;
        }
        ticksInWorld++;
        if (ticksInWorld == 20) {
            // A new player spawns at a random nearby spot; pin it so runs see the same picture.
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                var p = server.getPlayerList().getPlayers().get(0);
                int y = p.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, 8, 8);
                p.teleportTo(8.5, y, 8.5);
            });
        }
        if (ticksInWorld == 60 && MeshCheck.ON) {
            // Real blocks inside the build: extra, wrong and different ones, water, and blocks that only have another state.
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                for (String c : new String[] {"fill 10 -60 10 60 -57 30 minecraft:stone replace", "fill 20 -56 20 50 -54 50 minecraft:water",
                        "fill 0 -50 0 40 -49 40 minecraft:oak_stairs[facing=west]", "fill 30 -45 30 70 -44 60 minecraft:deepslate_bricks", "fill 40 -52 0 80 -51 40 minecraft:hopper[facing=down]",
                        "fill 70 -60 10 90 -55 40 minecraft:chest[facing=west]", "fill 60 -48 60 90 -47 90 minecraft:short_grass", "fill 0 -58 60 30 -50 90 minecraft:oak_leaves"}) {
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), c);
                }
            });
        }
        if (ticksInWorld == 60 && VideoFlight.ON) VideoFlight.prepare(mc);
        if (ticksInWorld == 60 && Tour.ZOO) {
            var server = mc.getSingleplayerServer();
            server.execute(() -> Tour.buildZoo(server));
        }
        if (LoadClicks.ON) {
            // Early, so that the background upgrade of the file is still running unless it was switched off.
            if (ticksInWorld >= 40 && LoadClicks.tick(mc)) {
                LOG.info("SWIFTBENCH DONE");
                done = true;
            }
            return;
        }
        long now = System.nanoTime();
        if (loadAt > 0) {
            // 0-4 s still, 4-12 s one full turn, 12-20 s holding the view of the storage (heaviest direction).
            long sinceLoad = now - loadAt;
            float sec = sinceLoad / 1e9f;
            float turn = EditStress.ON ? HEAVY_YAW : sec < 4 ? 0f : sec < 12 ? 360f * (sec - 4) / 8f : HEAVY_YAW;
            if ((!AbCheck.ON || sec < 12) && (!PictureCheck.ON && !Changes.ON || sec < 6)) {
                mc.player.setYRot(startYaw + turn);
                mc.player.setXRot(0f);
            }
            if (Boolean.getBoolean("swiftbench.profile")) {
                if (sampler == null && sinceLoad > PROFILE_FROM) {
                    sampler = Sampler.start(Thread.currentThread());
                } else if (sampler != null && !profiled && sinceLoad > PROFILE_FROM + PROFILE_FOR) {
                    profiled = true;
                    LOG.info("SWIFTPROF {}", sampler.stop());
                }
            }
            if (PictureCheck.ON ? sec > 6 && PictureCheck.showsKept() : sec > 19 && sec < 19.9) kept = keptNow();
            if (ticksInWorld % 10 == 0) {
                pending.append(String.format("%.1fs:%s ", sinceLoad / 1e9, pendingWork()));
            }
        }
        if (EditStress.ON && loadAt > 0 && now - loadAt > 5_000_000_000L && EditStress.tick(mc)) {
            LOG.info("SWIFTBENCH DONE");
            done = true;
            return;
        }
        if (ticksInWorld == SETTLE_TICKS - 100) {
            idleFrom = now;
            // Starting the recorder takes time itself, so for the loading phase it starts well before the load.
        } else if (ticksInWorld == SETTLE_TICKS - 40 && PROFILE_FROM < 0 && Boolean.getBoolean("swiftbench.profile")) {
            sampler = Sampler.start(Thread.currentThread());
        } else if (ticksInWorld == SETTLE_TICKS && !VideoFlight.ON) {
            LOG.info("SWIFTPROF loadAt {}", java.time.Instant.now());
            if (SlowFrames.ON) SlowFrames.watch(Thread.currentThread());
            load(mc);
        } else if (loadAt > 0 && now - loadAt > AFTER_NS && !EditStress.ON && !MeshCheck.ON) {
            report();
            done = true;
        }
    }

    /** Players wait in the main menu while Swiftmatica upgrades the file; this test joins its world at once, so it waits here. */
    private static boolean upgradeIsRunning() {
        FabricLoader loader = FabricLoader.getInstance();
        return loader.isModLoaded("swiftmatica") && !Files.isDirectory(loader.getConfigDir().resolve("swiftmatica/backups"));
    }

    static Object field(Object owner, String name) throws ReflectiveOperationException {
        java.lang.reflect.Field f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }

    /** meshes waiting (not started / queued) in the current view. */
    private static String pendingWork() {
        try {
            Object world = fi.dy.masa.litematica.render.LitematicaRenderer.getInstance().getWorldRenderer();
            int waiting = ((java.util.Collection<?>) field(world, "chunksToUpdate")).size();
            int queued = ((java.util.Collection<?>) field(field(world, "renderDispatcher"), "queueChunkUpdates")).size();
            return waiting + "+" + queued;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "?" + e;
        }
    }

    /** block entities + entities the schematic submitted last frame. */
    private static String drawn() {
        try {
            Object world = fi.dy.masa.litematica.render.LitematicaRenderer.getInstance().getWorldRenderer();
            java.lang.reflect.Method m = world.getClass().getDeclaredMethod("getSchematicRenderState");
            m.setAccessible(true);
            Object st = m.invoke(world);
            Class<?> c = st.getClass();
            int be = 0;
            java.util.Collection<?> all = (java.util.Collection<?>) field(st, "blockEntityStates");
            for (Object o : all) if (o != null) be++;
            int en = ((java.util.Collection<?>) field(st, "entityStates")).size();
            return be + "of" + all.size() + "/en" + en;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "?" + e;
        }
    }

    private static String kept = "none";

    /** What the kept-model store holds, if this mod version has one. */
    static String keptNow() {
        try {
            Class<?> c = Class.forName("swiftmatica.kept.KeptModels");
            StringBuilder out = new StringBuilder();
            java.util.Map<String, Integer> leftOver = new java.util.TreeMap<>();
            for (String name : new String[] {"containers", "frames"}) {
                java.lang.reflect.Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                Object store = f.get(null);
                if (store == null) { out.append(name).append("=null "); continue; }
                int cells = 0, parts = 0, indices = 0, others = 0;
                java.util.Map<?, ?> columns = (java.util.Map<?, ?>) field(store, "columns");
                for (Object column : columns.values()) {
                    others += ((java.util.Collection<?>) field(column, "others")).size();
                    for (Object left : (java.util.Collection<?>) field(column, "others")) {
                        leftOver.merge(left instanceof net.minecraft.world.entity.decoration.ItemFrame frame
                                ? frame.getItem().getItem().toString() + (frame.getItem().hasFoil() ? "*" : "") : left.getClass().getSimpleName(), 1, Integer::sum);
                    }
                    for (Object cell : (java.util.Collection<?>) field(column, "cells")) {
                        cells++;
                        for (Object part : (java.util.Collection<?>) field(cell, "parts")) { parts++; indices += (Integer) field(part, "indexCount"); }
                    }
                }
                out.append(String.format("%s: columns=%d cells=%d parts=%d quads=%d notKept=%d onScreenCells=%d; ", name, columns.size(), cells, parts, indices / 6, others, ((java.util.Collection<?>) field(store, "onScreen")).size()));
            }
            return out + "left over: " + leftOver;
        } catch (ClassNotFoundException e) {
            return "not in this version";
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "?" + e;
        }
    }

    private static long phaseT0;
    private static final long[] phaseNs = new long[2], phaseCalls = new long[2], phaseAll = new long[2], phaseDrawn = new long[2];

    public static void phaseStart() { phaseT0 = System.nanoTime(); }

    /** Only counted while holding the heavy view. */
    public static void phaseEnd(int i, Object state, String list) {
        long now = System.nanoTime();
        if (loadAt < 0 || now < loadAt + (AbCheck.ON ? 12_000_000_000L : 14_000_000_000L) || done) return;
        phaseNs[i] += now - phaseT0;
        phaseCalls[i]++;
        try {
            java.util.Collection<?> all = (java.util.Collection<?>) field(state, list);
            if (AbCheck.ON) AbCheck.drew(i, all);
            phaseAll[i] += all.size();
            for (Object o : all) if (o != null) phaseDrawn[i]++;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String phase(int i) {
        long c = Math.max(1, phaseCalls[i]);
        return String.format("%.2fms/frame, list %d, drawn %d", phaseNs[i] / 1e6 / c, phaseAll[i] / c, phaseDrawn[i] / c);
    }

    private static void load(Minecraft mc) {
        mc.player.setXRot(0f);
        startYaw = 0f;
        LOG.info("SWIFTBENCH position {}", mc.player.position());
        String file = System.getProperty("swiftbench.file", "Autostorage.litematic");
        Path dir = DataManager.getSchematicsBaseDirectory();
        long t0 = System.nanoTime();
        LitematicaSchematic schematic = Tour.ZOO ? Tour.zooSchematic(mc) : LitematicaSchematic.createFromFile(dir, file);
        placedAt = BlockPos.containing(mc.player.position());
        long t1 = System.nanoTime();
        if (schematic == null) {
            LOG.error("SWIFTBENCH could not load {}", file);
            done = true;
            return;
        }
        SchematicHolder.getInstance().addSchematic(schematic, true);
        SchematicPlacementManager manager = DataManager.getSchematicPlacementManager();
        SchematicPlacement placement = SchematicPlacement.createFor(schematic, BlockPos.containing(mc.player.position()), "bench", true, true);
        manager.addSchematicPlacement(placement, true);
        manager.setSelectedSchematicPlacement(placement);
        long t2 = System.nanoTime();
        loadAt = t2;
        LOG.info("SWIFTBENCH loadFileMs={} placementMs={}", (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000);
    }

    private static void report() {
        long[] idle = frames.stream().filter(f -> f[0] <= loadAt).mapToLong(f -> f[1]).toArray();
        long[] after = frames.stream().filter(f -> f[0] > loadAt).mapToLong(f -> f[1]).toArray();
        LOG.info("SWIFTBENCH idle  {}", stats(idle, idleFrom, loadAt));
        LOG.info("SWIFTBENCH after {}", stats(after, loadAt, loadAt + AFTER_NS));
        long holdFrom = loadAt + 14_000_000_000L;
        long[] turn = frames.stream().filter(f -> f[0] > loadAt + 4_000_000_000L && f[0] <= loadAt + 12_000_000_000L).mapToLong(f -> f[1]).toArray();
        LOG.info("SWIFTBENCH turn  {}", stats(turn, loadAt + 4_000_000_000L, loadAt + 12_000_000_000L));
        long[] hold = frames.stream().filter(f -> f[0] > holdFrom && f[0] <= loadAt + 20_000_000_000L).mapToLong(f -> f[1]).toArray();
        LOG.info("SWIFTBENCH hold  {}", stats(hold, holdFrom, loadAt + 20_000_000_000L));
        StringBuilder perSecond = new StringBuilder();
        for (int s = 0; s < 20; s++) {
            long from = loadAt + s * 1_000_000_000L;
            long to = from + 1_000_000_000L;
            long[] bucket = frames.stream().filter(f -> f[0] > from && f[0] <= to).mapToLong(f -> f[1]).toArray();
            long max = Arrays.stream(bucket).max().orElse(0) / 1_000_000;
            perSecond.append(bucket.length).append("fps/").append(max).append("ms ");
        }
        LOG.info("SWIFTBENCH perSecond(fps/maxFrame) {}", perSecond.toString().trim());
        // The time is when the frame ended, counted from the end of loading.
        LOG.info("SWIFTBENCH slowest frames {}", frames.stream().filter(f -> f[0] > loadAt && f[0] < loadAt + 4_000_000_000L)
                .sorted((f, g) -> Long.compare(g[1], f[1])).limit(14).sorted((f, g) -> Long.compare(f[0], g[0]))
                .map(f -> f[1] / 1_000_000 + "ms at " + (f[0] - loadAt) / 1_000_000).toList());
        if (SlowFrames.ON) SlowFrames.report(frames, loadAt);
        LOG.info("SWIFTBENCH pendingMeshes(waiting+queued) {}", pending.toString().trim());
        LOG.info("SWIFTBENCH prepare containers: {} | entities: {}", phase(0), phase(1));
        LOG.info("SWIFTBENCH kept {}", kept);
        if (AbCheck.ON) LOG.info("SWIFTBENCH ab {}", AbCheck.result());
        LOG.info("SWIFTBENCH DONE");
    }

    private static String stats(long[] d, long from, long to) {
        if (d.length == 0) {
            return "no frames";
        }
        long[] s = d.clone();
        Arrays.sort(s);
        double seconds = (to - from) / 1e9;
        long over50 = Arrays.stream(s).filter(x -> x > 50_000_000L).count();
        long over100 = Arrays.stream(s).filter(x -> x > 100_000_000L).count();
        return String.format("frames=%d avgFps=%.0f p50=%.1fms p99=%.1fms max=%.0fms over50ms=%d over100ms=%d",
                s.length, s.length / seconds, s[s.length / 2] / 1e6, s[(int) (s.length * 0.99)] / 1e6, s[s.length - 1] / 1e6, over50, over100);
    }
}
