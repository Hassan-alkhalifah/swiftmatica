package swiftbench;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.gui.GuiSchematicLoad;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.button.IButtonActionListener;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/**
 * Presses the real buttons of Litematica's load menu and reports how long the game stood still and what came out.
 * Each step: press a button on a file, do something else meanwhile, then look at the result. Works without the tested mod.
 */
final class LoadClicks {
    static final boolean ON = Boolean.getBoolean("swiftbench.click");
    private static final String FILE = "Autostorage.litematic", BROKEN = "broken.litematic", SMALL = "small.litematic";
    private static final int LOAD = 0, MATERIAL_LIST = 1, RENAME = 2;
    private static final int MAX_TICKS = 500;
    /** Changes the world while the file is being read, instead of the other steps. The build must not appear in the other world. */
    private static final boolean WORLDS = Boolean.getBoolean("swiftbench.clickWorlds");

    private record Step(String name, String file, int button, boolean pressTwice, boolean closeMenu) {}

    private static final List<Step> STEPS = WORLDS ? List.of(new Step("load, then go to the Nether", FILE, LOAD, false, true)) : List.of(
            new Step("load, pressed twice, menu closed, player walks away", FILE, LOAD, true, true),
            new Step("load, menu stays open", FILE, LOAD, false, false),
            new Step("material list, menu stays open", SMALL, MATERIAL_LIST, false, false),
            new Step("material list, menu closed", SMALL, MATERIAL_LIST, false, true),
            new Step("material list that makes Litematica 0.30.2 fail", FILE, MATERIAL_LIST, false, false),
            new Step("rename, menu stays open", FILE, RENAME, false, false),
            new Step("broken file", BROKEN, LOAD, false, false));
    private static int step = -1, ticks;
    private static int placementsBefore;
    private static BlockPos clickedAt;
    private static long clickedNs, clickNs, slowestFrame, readyNs;
    private static final StringBuilder slow = new StringBuilder();
    private static final List<long[]> frames = new java.util.ArrayList<>();

    static void frame(long ns) {
        if (step < 0 || clickedNs == 0) return;
        if (ns > 60_000_000L) slow.append(String.format("%d ms at %d, ", ns / 1_000_000, (System.nanoTime() - clickedNs) / 1_000_000));
        slowestFrame = Math.max(slowestFrame, ns);
        if (SlowFrames.ON) frames.add(new long[] {System.nanoTime(), ns});
    }

    /** @return true when all steps are done */
    static boolean tick(Minecraft mc) {
        try {
            if (step < 0) {
                byte[] all = Files.readAllBytes(folder().resolve(FILE));
                Files.write(folder().resolve(BROKEN), java.util.Arrays.copyOf(all, all.length / 3));
                AreaSelection area = new AreaSelection();
                BlockPos at = mc.player.blockPosition();
                area.addSubRegionBox(new Box(at.offset(-3, -3, -3), at.offset(3, 1, 3), "ground"), false);
                LitematicaSchematic.createFromWorld(mc.level, area, new LitematicaSchematic.SchematicSaveInfo(false, false), "bench", text -> {})
                        .writeToFile(folder(), SMALL, true);
                mc.player.setYRot(140f);
                step = 0;
                ticks = 0;
            }
            Step now = STEPS.get(step);
            ticks++;
            if (ticks == 2) GuiBase.openGui(new GuiSchematicLoad());
            if (ticks == 6) press(mc, now);
            if (ticks == 7 && now.closeMenu) {
                mc.gui.setScreen(null);
                mc.player.setPos(mc.player.getX() + 6, mc.player.getY(), mc.player.getZ() + 3);
            }
            if (ticks == 8 && WORLDS) {
                var server = mc.getSingleplayerServer();
                server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                        "execute in minecraft:the_nether run tp @a 0 90 0"));
            }
            if (ticks > 8 && WORLDS) messages(mc);
            if (ticks > 7 && readyNs == 0 && ready(mc, now)) readyNs = System.nanoTime();
            // A little longer than needed, to see things that come too late or twice.
            boolean over = readyNs != 0 && System.nanoTime() - readyNs > 1_500_000_000L;
            if (over || ticks > (now.file.equals(BROKEN) || now.name.contains("fail") || now.closeMenu && now.button != LOAD ? 120 : MAX_TICKS)) {
                report(mc, now);
                mc.gui.setScreen(null);
                step++;
                ticks = 0;
                readyNs = 0;
            }
            return step == STEPS.size();
        } catch (IOException | ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String lastMessages = "";

    /** Prints what the player is told in the game, once for each change. */
    private static void messages(Minecraft mc) throws ReflectiveOperationException {
        var renderer = fi.dy.masa.malilib.util.InfoUtils.class.getDeclaredField("IN_GAME_MESSAGES");
        renderer.setAccessible(true);
        var list = fi.dy.masa.malilib.render.MessageRenderer.class.getDeclaredField("messages");
        list.setAccessible(true);
        var text = fi.dy.masa.malilib.gui.Message.class.getDeclaredField("messageLines");
        text.setAccessible(true);
        var now = new StringBuilder();
        for (Object message : (List<?>) list.get(renderer.get(null))) now.append(text.get(message)).append(' ');
        if (!now.toString().equals(lastMessages)) {
            lastMessages = now.toString();
            SwiftBench.LOG.info("SWIFTBENCH click tick {} in {}: {}", ticks, mc.level.dimension().identifier(), lastMessages);
        }
    }

    private static Path folder() { return DataManager.getSchematicsBaseDirectory(); }

    private static int placements() { return DataManager.getSchematicPlacementManager().getAllSchematicsPlacements().size(); }

    private static boolean ready(Minecraft mc, Step now) {
        return now.button == LOAD ? placements() > placementsBefore : mc.gui.screen() != null && !(mc.gui.screen() instanceof GuiSchematicLoad);
    }

    private static void press(Minecraft mc, Step now) throws ReflectiveOperationException {
        var gui = (GuiSchematicLoad) mc.gui.screen();
        var getList = fi.dy.masa.malilib.gui.GuiListBase.class.getDeclaredMethod("getListWidget");
        getList.setAccessible(true);
        var list = (fi.dy.masa.litematica.gui.widgets.WidgetSchematicBrowser) getList.invoke(gui);
        var entries = list.getCurrentEntries();
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).name().equals(now.file)) list.setLastSelectedEntry(entries.get(i), i);
        }
        Class<?> type = Class.forName("fi.dy.masa.litematica.gui.GuiSchematicLoad$ButtonListener$Type");
        var create = Class.forName("fi.dy.masa.litematica.gui.GuiSchematicLoad$ButtonListener").getDeclaredConstructor(type, GuiSchematicLoad.class);
        create.setAccessible(true);
        var listener = (IButtonActionListener) create.newInstance(type.getEnumConstants()[now.button], gui);
        placementsBefore = placements();
        clickedAt = BlockPos.containing(mc.player.position());
        slowestFrame = readyNs = 0;
        if (SlowFrames.ON) SlowFrames.watch(Thread.currentThread());
        clickedNs = System.nanoTime();
        listener.actionPerformedWithButton(null, 0);
        if (now.pressTwice) listener.actionPerformedWithButton(null, 0);
        clickNs = System.nanoTime() - clickedNs;
    }

    private static void report(Minecraft mc, Step now) {
        var all = DataManager.getSchematicPlacementManager().getAllSchematicsPlacements();
        String place = now.button != LOAD || all.size() == placementsBefore ? "" : ", placed where clicked=" + all.getLast().getOrigin().equals(clickedAt);
        SwiftBench.LOG.info("SWIFTBENCH click [{}] click took {} ms, slowest frame {} ms, result after {} ms, new placements {}{}, screen {}, slow frames: {}", now.name,
                clickNs / 1_000_000, slowestFrame / 1_000_000, readyNs == 0 ? "-" : (readyNs - clickedNs) / 1_000_000, all.size() - placementsBefore, place,
                mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName(), slow);
        if (SlowFrames.ON) SlowFrames.report(frames, clickedNs);
        frames.clear();
        slow.setLength(0);
        clickedNs = 0;
    }
}
