package swiftbench;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.data.SchematicHolder;
import fi.dy.masa.litematica.render.LitematicaRenderer;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacementManager;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.malilib.gui.Message;
import fi.dy.masa.malilib.gui.interfaces.IMessageConsumer;
import fi.dy.masa.malilib.util.LayerMode;
import java.io.IOException;
import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import javax.management.ObjectName;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Plays on a server for a long time: flying, building, layers, moving the placement, the nether, reconnecting, reloading textures.
 * Every round ends with a look at the memory, and the first and last round compare the picture with Litematica's own.
 */
final class ServerRun {
    static final int MINUTES = Integer.getInteger("swiftbench.server", 0);
    static final boolean ON = MINUTES > 0;
    private static final String ADDRESS = System.getProperty("swiftbench.address", "127.0.0.1:25599");
    private static final Path CONSOLE = Path.of(System.getProperty("swiftbench.console", "console.txt"));
    private static final String PLAYER = "ModGuest";
    /** For trying the test itself: do the rare steps in every round. */
    private static final boolean EVERYTHING = Boolean.getBoolean("swiftbench.everything");
    /** Plays the rounds from "first" to "last" instead of a number of minutes and saves the heap at the end: shows what keeps old worlds in memory. */
    private static final int FIRST_ROUND = Integer.getInteger("swiftbench.first", 1);
    private static final int LAST_ROUND = Integer.getInteger("swiftbench.last", 0);
    /** Only changes worlds, without pictures, building and flying. */
    private static final boolean WORLDS_ONLY = Boolean.getBoolean("swiftbench.worlds");
    private static final BlockPos ORIGIN = new BlockPos(8, -60, 8);
    private static final Pose STORAGE = new Pose(8.5, -60, 8.5, 320f, 0f);
    private static final Pose[] VIEWS = {STORAGE, new Pose(8.5, -60, 8.5, 320f, -30f), new Pose(60.5, -50, 60.5, 200f, 10f),
            new Pose(100.5, 20, -40.5, 0f, 30f), new Pose(150.5, -40, 150.5, 135f, 0f), new Pose(110.5, -30, 100.5, 45f, -20f)};
    private static final int QUIET_TICKS = 40;
    private static final BooleanSupplier ALWAYS = () -> true;
    /** Objects that must not pile up. */
    private static final List<String> WATCHED = List.of("net.minecraft.client.multiplayer.ClientLevel", "net.minecraft.world.level.chunk.LevelChunk",
            "fi.dy.masa.litematica.world.WorldSchematic", "fi.dy.masa.litematica.world.ChunkSchematic",
            "fi.dy.masa.litematica.schematic.LitematicaSchematic", "fi.dy.masa.litematica.schematic.placement.SchematicPlacement",
            "fi.dy.masa.litematica.render.schematic.ChunkRendererSchematicVbo", "fi.dy.masa.litematica.render.schematic.ColumnTicket",
            "fi.dy.masa.litematica.render.schematic.ColumnMesh", "fi.dy.masa.litematica.render.schematic.FastMeshing",
            "swiftmatica.kept.KeptCell", "swiftmatica.kept.KeptPart", "java.lang.Thread");
    private static final IMessageConsumer QUIET = new IMessageConsumer() {
        @Override public void addMessage(Message.MessageType type, String text, Object... args) {}
        @Override public void addMessage(Message.MessageType type, int time, String text, Object... args) {}
    };

    private record Pose(double x, double y, double z, float yaw, float pitch) {}
    private record Step(String name, double min, double max, BooleanSupplier ready, Runnable start) {}

    private static final ArrayDeque<Step> steps = new ArrayDeque<>();
    private static final List<Long> frames = new ArrayList<>();
    private static Step step;
    private static Pose pose;
    private static float turnPerSecond;
    private static double[] flight;
    private static long stepFrom, lastFrame, startedAt;
    private static int round = FIRST_ROUND - 1, quiet, lastLook;
    private static List<BlockPos> built = List.of();
    private static boolean done;
    private static Object normalConfig;

    static void onFrame() {
        long now = System.nanoTime();
        if (step != null && !done) frames.add(now - lastFrame);
        lastFrame = now;
    }

    static void tick(Minecraft mc) {
        if (done) return;
        try {
            if (mc.gui.screen() instanceof DisconnectedScreen lost) {
                SwiftBench.LOG.error("SWIFTBENCH thrown out during {}: {}", step == null ? "-" : step.name(), lost.getNarrationMessage().getString());
                finish();
                return;
            }
            if (step == null && steps.isEmpty()) {
                if (!(mc.gui.screen() instanceof TitleScreen) || mc.gui.overlay() != null || upgradeIsRunning()) return;
                planFirst(mc);
            }
            double sec = (System.nanoTime() - stepFrom) / 1e9;
            look();
            if (step != null) {
                move(mc, sec);
                boolean ready = sec >= step.min() && step.ready().getAsBoolean();
                if (!ready && sec < step.max()) return;
                report(sec, ready);
            }
            if (steps.isEmpty()) planNext(mc);
            step = steps.poll();
            if (step == null) {
                finish();
                return;
            }
            quiet = 0;
            step.start().run();
            stepFrom = System.nanoTime();
            frames.clear();
        } catch (RuntimeException e) {
            SwiftBench.LOG.error("SWIFTBENCH the test itself failed in {}", step == null ? "-" : step.name(), e);
            finish();
        }
    }

    private static void finish() {
        done = true;
        SwiftBench.LOG.info("SWIFTBENCH DONE");
    }

    private static boolean upgradeIsRunning() {
        FabricLoader loader = FabricLoader.getInstance();
        return loader.isModLoaded("swiftmatica") && !Files.isDirectory(loader.getConfigDir().resolve("swiftmatica/backups"));
    }

    // ---- the plan ----

    private static void planFirst(Minecraft mc) {
        startedAt = System.nanoTime();
        add("menu", 5, 5, ALWAYS, () -> {});
        add("join", 3, 60, () -> mc.player != null && quietNow(), () -> connect(mc));
        add("prepare", 3, 30, ServerRun::quietNow, () -> {
            console("gamemode spectator " + PLAYER, "difficulty peaceful", "kill @e[type=!minecraft:player]", "time set noon", "weather clear");
            goTo(STORAGE);
        });
        add("load", 2, 60, ServerRun::quietNow, () -> load(mc));
        if (!WORLDS_ONLY) planPictures(mc, "start");
    }

    private static void planNext(Minecraft mc) {
        if (round < 0) return;
        if (LAST_ROUND > 0 && round == LAST_ROUND) {
            round = -1;
            add("heapDump", 1, 1, ALWAYS, () -> saveHeap(mc));
            return;
        }
        boolean last = LAST_ROUND == 0 && (System.nanoTime() - startedAt) / 60e9 >= MINUTES;
        if (last) {
            round = -1;
            planPictures(mc, "end");
            add("memory", 1, 1, ALWAYS, ServerRun::memory);
            return;
        }
        round++;
        if (!WORLDS_ONLY) planPlaying(mc);
        planWorldChanges(mc);
        add("memory", 1, 1, ALWAYS, ServerRun::memory);
    }

    private static void planPlaying(Minecraft mc) {
        SchematicPlacement[] placed = new SchematicPlacement[1];
        add("hold", 15, 15, ALWAYS, () -> { pose = STORAGE; console("time set noon", "weather clear"); });
        add("turn", 8, 8, ALWAYS, () -> turnPerSecond = 45);
        add("flight", 16, 16, ALWAYS, () -> { turnPerSecond = 0; flight = new double[] {8.5, -60, 8.5, 150.5, 20, 150.5}; });
        add("oneLayer", 3, 3, ALWAYS, () -> { flight = null; pose = STORAGE; layers(LayerMode.SINGLE_LAYER); });
        add("below", 3, 3, ALWAYS, () -> layers(LayerMode.ALL_BELOW));
        add("allLayers", 1, 40, ServerRun::quietNow, () -> layers(LayerMode.ALL));
        add("build", 4, 40, ServerRun::quietNow, () -> build(mc));
        add("remove", 4, 40, ServerRun::quietNow, ServerRun::remove);
        add("moved", 3, 40, ServerRun::quietNow, () -> { placed[0] = placement(); placed[0].setOrigin(ORIGIN.offset(3, 1, 5), text -> {}); });
        add("rotated", 3, 40, ServerRun::quietNow, () -> placed[0].setRotation(Rotation.CLOCKWISE_90, QUIET));
        add("mirrored", 3, 40, ServerRun::quietNow, () -> { placed[0].setRotation(Rotation.NONE, QUIET); placed[0].setMirror(Mirror.LEFT_RIGHT, QUIET); });
        add("movedBack", 3, 40, ServerRun::quietNow, () -> { placed[0].setMirror(Mirror.NONE, QUIET); placed[0].setOrigin(ORIGIN, text -> {}); });
        add("farAway", 8, 8, ALWAYS, () -> goTo(new Pose(1200.5, -60, 1200.5, 0f, 0f)));
        add("return", 2, 60, ServerRun::quietNow, () -> goTo(STORAGE));
    }

    private static void planWorldChanges(Minecraft mc) {
        add("nether", 8, 8, ALWAYS, () -> { pose = null; console("execute in minecraft:the_nether run tp " + PLAYER + " 8 100 8"); });
        add("overworld", 3, 60, ServerRun::quietNow, () -> goTo(STORAGE));
        if (EVERYTHING || round % 3 == 0) {
            add("leave", 4, 30, () -> mc.level == null, () -> { pose = null; mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE); });
            add("rejoin", 4, 60, () -> mc.player != null && placements() == 1 && quietNow(), () -> connect(mc));
            add("rejoined", 3, 40, ServerRun::quietNow, () -> goTo(STORAGE));
        }
        if (EVERYTHING || round % 4 == 0) add("textures", 5, 60, () -> mc.gui.overlay() == null && quietNow(), mc::reloadResourcePacks);
        if (EVERYTHING || round % 5 == 0) {
            add("unload", 3, 3, ALWAYS, ServerRun::unload);
            add("loadAgain", 2, 60, ServerRun::quietNow, () -> load(mc));
        }
    }

    /** Takes every view as the long game left it, then lets Litematica alone build everything anew and takes it twice more. */
    private static void planPictures(Minecraft mc, String folder) {
        add("freeze", 2, 40, ServerRun::quietNow, () -> {
            console("tick freeze", "time set noon");
            if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
            goTo(STORAGE);
        });
        // Landscape that is still arriving would look like a difference, so every place is visited once before.
        for (Pose view : VIEWS) add("visit", 3, 40, ServerRun::quietNow, () -> pose = view);
        for (String shot : new String[] {"on", "offA", "offB"}) {
            if (shot.equals("offA")) add("litematicaAlone", 3, 90, ServerRun::quietNow, () -> { goTo(STORAGE); alone(true); });
            for (int v = 0; v < VIEWS.length; v++) {
                int view = v;
                add("look-" + shot + view, 2, 40, ServerRun::quietNow, () -> pose = VIEWS[view]);
                add("shot-" + shot + view, 0.3, 0.3, ALWAYS, () -> photo(mc, folder, String.format("v%02d-%s.png", view, shot)));
            }
        }
        add("normalAgain", 3, 90, ServerRun::quietNow, () -> {
            alone(false);
            mc.gui.hud.toggle();
            console("tick unfreeze");
            goTo(STORAGE);
        });
    }

    private static void add(String name, double min, double max, BooleanSupplier ready, Runnable start) {
        steps.add(new Step(name, min, max, ready, start));
    }

    // ---- what the player does ----

    private static void connect(Minecraft mc) {
        ServerData server = new ServerData("Test", ADDRESS, ServerData.Type.OTHER);
        ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(ADDRESS), server, false, null);
    }

    private static void goTo(Pose target) {
        flight = null;
        turnPerSecond = 0;
        pose = target;
        console(String.format("execute in minecraft:overworld run tp %s %.1f %.1f %.1f %.0f %.0f", PLAYER, target.x, target.y, target.z, target.yaw, target.pitch));
    }

    private static void move(Minecraft mc, double sec) {
        if (mc.player == null || pose == null || (System.nanoTime() - stepFrom) < 1_000_000_000L && Math.abs(mc.player.getX() - pose.x) > 100) return;
        double x = pose.x, y = pose.y, z = pose.z;
        if (flight != null) {
            // Through the build and back, at about 26 blocks per second.
            double part = 1 - Math.abs(1 - Math.min(2, sec / 8));
            x = flight[0] + (flight[3] - flight[0]) * part;
            y = flight[1] + (flight[4] - flight[1]) * part;
            z = flight[2] + (flight[5] - flight[2]) * part;
        }
        mc.player.setDeltaMovement(0, 0, 0);
        mc.player.setPos(x, y, z);
        mc.player.setYRot(pose.yaw + (float) (turnPerSecond * sec));
        mc.player.setXRot(pose.pitch);
        mc.player.setOldPosAndRot();
    }

    private static void layers(LayerMode mode) {
        var range = DataManager.getRenderLayerRange();
        range.setLayerMode(mode);
        if (mode == LayerMode.SINGLE_LAYER) range.setLayerSingle(ORIGIN.getY() + 4 + round % 20);
        if (mode == LayerMode.ALL_BELOW) range.setLayerBelow(ORIGIN.getY() + 9 + round % 20);
    }

    /** Right, wrong and extra blocks, as a player on a server would place them. */
    private static void build(Minecraft mc) {
        var world = SchematicWorldHandler.getSchematicWorld();
        built = nearestChests(mc);
        List<String> lines = new ArrayList<>(List.of("fill 20 -56 20 50 -54 50 minecraft:stone", "fill 10 -50 10 40 -49 40 minecraft:oak_stairs[facing=west]",
                "fill 60 -58 10 80 -56 30 minecraft:chest[facing=west]"));
        for (BlockPos pos : built) {
            lines.add(String.format("setblock %d %d %d %s", pos.getX(), pos.getY(), pos.getZ(), BlockStateParser.serialize(world.getBlockState(pos))));
        }
        console(lines.toArray(String[]::new));
    }

    private static void remove() {
        List<String> lines = new ArrayList<>(List.of("fill 20 -56 20 50 -54 50 minecraft:air", "fill 10 -50 10 40 -49 40 minecraft:air",
                "fill 60 -58 10 80 -56 30 minecraft:air"));
        for (BlockPos pos : built) lines.add(String.format("setblock %d %d %d minecraft:air", pos.getX(), pos.getY(), pos.getZ()));
        console(lines.toArray(String[]::new));
    }

    private static List<BlockPos> nearestChests(Minecraft mc) {
        var world = SchematicWorldHandler.getSchematicWorld();
        List<BlockPos> all = new ArrayList<>();
        for (int x = 0; x <= 12; x++) for (int z = 0; z <= 12; z++) {
            for (BlockEntity b : world.getChunk(x, z).getBlockEntities().values()) {
                if (b.getBlockState().getBlock() instanceof ChestBlock) all.add(b.getBlockPos().immutable());
            }
        }
        all.sort(Comparator.comparingDouble(p -> p.distSqr(mc.player.blockPosition())));
        return List.copyOf(all.subList(0, Math.min(60, all.size())));
    }

    private static void load(Minecraft mc) {
        long from = System.nanoTime();
        LitematicaSchematic schematic = LitematicaSchematic.createFromFile(DataManager.getSchematicsBaseDirectory(), "Autostorage.litematic");
        if (schematic == null) throw new IllegalStateException("could not load the build");
        SchematicHolder.getInstance().addSchematic(schematic, true);
        SchematicPlacementManager manager = DataManager.getSchematicPlacementManager();
        SchematicPlacement placement = SchematicPlacement.createFor(schematic, ORIGIN, "bench", true, true);
        manager.addSchematicPlacement(placement, true);
        manager.setSelectedSchematicPlacement(placement);
        SwiftBench.LOG.info("SWIFTBENCH loadCallMs={}", (System.nanoTime() - from) / 1_000_000);
    }

    private static void unload() {
        SchematicPlacement placement = placement();
        DataManager.getSchematicPlacementManager().removeSchematicPlacement(placement);
        SchematicHolder.getInstance().removeSchematic(placement.getSchematic());
    }

    private static int placements() { return DataManager.getSchematicPlacementManager().getAllSchematicsPlacements().size(); }

    private static SchematicPlacement placement() { return DataManager.getSchematicPlacementManager().getAllSchematicsPlacements().getFirst(); }

    /** Switches every part of Swiftmatica off, or back on, and builds all meshes anew. */
    private static void alone(boolean alone) {
        if (!FabricLoader.getInstance().isModLoaded("swiftmatica")) return;
        try {
            Field f = Class.forName("swiftmatica.Swiftmatica").getDeclaredField("config");
            f.setAccessible(true);
            if (alone) {
                normalConfig = f.get(null);
                f.set(null, new swiftmatica.FastLoadConfig(true, true, 5, 4, false, false, false, false));
            } else {
                f.set(null, normalConfig);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        LitematicaRenderer.getInstance().loadRenderers(null);
    }

    private static void console(String... lines) {
        try {
            Files.writeString(CONSOLE, String.join("\n", lines) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void photo(Minecraft mc, String folder, String name) {
        Path file = mc.gameDirectory.toPath().resolve("pics").resolve(folder).resolve(name);
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> PictureCheck.save(image, file));
    }

    // ---- what the test measures ----

    /** Counts the ticks in which no schematic part was waiting and no chunk came or went. */
    private static void look() {
        Minecraft mc = Minecraft.getInstance();
        var world = SchematicWorldHandler.getSchematicWorld();
        if (mc.level == null || world == null) {
            quiet = 0;
            return;
        }
        int now = 31 * world.getChunkSource().getLoadedChunksCount() + mc.level.getChunkSource().getLoadedChunksCount();
        quiet = now == lastLook && waiting() == 0 ? quiet + 1 : 0;
        lastLook = now;
    }

    private static boolean quietNow() { return quiet >= QUIET_TICKS; }

    private static int waiting() {
        try {
            Object world = LitematicaRenderer.getInstance().getWorldRenderer();
            int waiting = ((java.util.Collection<?>) SwiftBench.field(world, "chunksToUpdate")).size();
            Object dispatcher = SwiftBench.field(world, "renderDispatcher");
            waiting += dispatcher == null ? 0 : ((java.util.Collection<?>) SwiftBench.field(dispatcher, "queueChunkUpdates")).size();
            return waiting + (meshingIdle() ? 0 : 1);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean meshingIdle() throws ReflectiveOperationException {
        if (!FabricLoader.getInstance().isModLoaded("swiftmatica")) return true;
        Field f = Class.forName("fi.dy.masa.litematica.render.schematic.FastMeshing").getDeclaredField("active");
        f.setAccessible(true);
        Object active = f.get(null);
        return active == null || ((swiftmatica.mesh.MeshQueue<?, ?>) SwiftBench.field(active, "queue")).isIdle();
    }

    private static void report(double sec, boolean ready) {
        long[] sorted = frames.stream().mapToLong(Long::longValue).sorted().toArray();
        if (sorted.length == 0) return;
        SwiftBench.LOG.info("SWIFTBENCH step round={} name={} sec={} fps={} p50={} p99={} longest={}{}", round, step.name(), one(sec), Math.round(sorted.length / sec),
                one(sorted[sorted.length / 2] / 1e6), one(sorted[(int) (sorted.length * 0.99)] / 1e6), one(sorted[sorted.length - 1] / 1e6), ready ? "" : " TIMEOUT waiting=" + waiting());
    }

    private static String one(double value) { return String.format("%.1f", value); }

    private static void memory() {
        String counts = histogram(); // also cleans the heap
        var heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        String buffers = ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class).stream().filter(p -> p.getName().equals("direct"))
                .map(p -> p.getCount() + "/" + (p.getMemoryUsed() >> 20) + "MB").collect(Collectors.joining());
        long workers = Thread.getAllStackTraces().keySet().stream().filter(t -> t.getName().startsWith("Swiftmatica")).count();
        SwiftBench.LOG.info("SWIFTBENCH memory round={} minute={} heapMB={} direct={} swiftThreads={} placements={} | {} | {}", round, one((System.nanoTime() - startedAt) / 60e9),
                heap.getUsed() >> 20, buffers, workers, placements(), SwiftBench.keptNow(), counts);
    }

    private static void saveHeap(Minecraft mc) {
        try {
            ManagementFactory.getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class)
                    .dumpHeap(mc.gameDirectory.toPath().resolve("worlds.hprof").toAbsolutePath().toString(), true);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String histogram() {
        try {
            String text = (String) ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"),
                    "gcClassHistogram", new Object[] {new String[0]}, new String[] {String[].class.getName()});
            return Arrays.stream(text.split("\n")).map(line -> line.trim().split("\\s+")).filter(p -> p.length >= 4 && WATCHED.contains(p[3]))
                    .map(p -> p[3].substring(p[3].lastIndexOf('.') + 1) + "=" + p[1]).sorted().collect(Collectors.joining(" "));
        } catch (javax.management.JMException e) {
            throw new IllegalStateException(e);
        }
    }

    private ServerRun() {}
}
