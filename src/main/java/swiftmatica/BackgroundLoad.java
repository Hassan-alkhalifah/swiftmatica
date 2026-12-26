package swiftmatica;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.gui.widgets.WidgetFileBrowserBase.DirectoryEntry;
import fi.dy.masa.malilib.util.InfoUtils;
import fi.dy.masa.malilib.util.input.InputUtils;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Reads a schematic on its own thread after a click in Litematica's load menu, then lets the same click continue with the
 * finished schematic. Everything except the reading stays on the main thread, and so do the fields here.
 */
public final class BackgroundLoad {
    private static final long QUIET_MS = 300;
    private static final Map<Path, Click> READING = new HashMap<>();
    private static Click finishing;

    /** What the player had selected, where they stood and what was switched on when they clicked. */
    public record Click(DirectoryEntry entry, Vec3 position, boolean shiftDown, boolean placeIt, ClientLevel level,
            LitematicaSchematic schematic) {
        private Click with(LitematicaSchematic loaded) {
            return new Click(entry, position, shiftDown, placeIt, level, loaded);
        }
    }

    private BackgroundLoad() {
    }

    public static void register() {
        // Leaving a world throws away what waits for the main thread, and a forgotten click would keep the whole world in memory.
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null) {
                READING.clear();
            }
        });
    }

    /** The click that is being continued right now, or null for a new one. */
    public static Click finishing() {
        return finishing;
    }

    public static void start(DirectoryEntry entry, Runnable continueClick) {
        Path file = entry.getFullPath();
        Minecraft mc = Minecraft.getInstance();
        if (READING.containsKey(file) && READING.get(file).level() == mc.level) {
            tell(MessageType.INFO, "Still loading %s; click again when it is done", entry);
            return;
        }
        Click click = new Click(entry, mc.player == null ? null : mc.player.position(), InputUtils.isShiftDown(),
                DataManager.getInstance().getCreatePlacementOnLoad(), mc.level, null);
        READING.put(file, click);
        CompletableFuture.delayedExecutor(QUIET_MS, TimeUnit.MILLISECONDS, mc).execute(() -> {
            if (READING.get(file) == click) {
                tell(MessageType.INFO, "Loading %s in the background; you can keep playing", entry);
            }
        });
        new UpgraderThread(() -> {
            LitematicaSchematic schematic = read(entry);
            mc.execute(() -> {
                READING.remove(file, click);
                finish(click.with(schematic), continueClick);
            });
        }, "Swiftmatica-Loader", Thread.NORM_PRIORITY, true).start();
    }

    private static LitematicaSchematic read(DirectoryEntry entry) {
        Path file = entry.getFullPath();
        try {
            BusyFiles.claim(file);
            try {
                return LitematicaSchematic.createFromFile(entry.getDirectory(), entry.name());
            } finally {
                BusyFiles.release(file);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException | StackOverflowError | OutOfMemoryError | LinkageError | AssertionError e) {
            tellFailed(entry, e);
        }
        return null;
    }

    private static void finish(Click click, Runnable continueClick) {
        if (click.schematic() == null) {
            return; // Litematica has already told the player why.
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != click.level()) {
            if (mc.level != null) {
                tell(MessageType.WARNING, "You changed worlds while %s was loading; click again to use it here", click.entry());
            }
            return;
        }
        finishing = click;
        try {
            continueClick.run();
        } catch (RuntimeException e) {
            // Litematica 0.30.2 fails here for the material list of some builds. The game would only write it to the log.
            tellFailed(click.entry(), e);
        } finally {
            finishing = null;
        }
    }

    private static void tellFailed(DirectoryEntry entry, Throwable reason) {
        Swiftmatica.LOGGER.error("Could not load {}", entry.getFullPath(), reason);
        tell(MessageType.ERROR, "Could not load %s; the log has the details", entry);
    }

    private static void tell(MessageType type, String text, DirectoryEntry entry) {
        InfoUtils.showGuiOrInGameMessage(type, text, entry.name());
    }
}
