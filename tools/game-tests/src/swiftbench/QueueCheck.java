package swiftbench;

import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.render.LitematicaRenderer;
import java.util.Collection;

/** Hides the overlay for a while and shows it again: how much waits in Litematica's draw queue, and how long the first frame takes. */
final class QueueCheck {
    static final boolean ON = Boolean.getBoolean("swiftbench.queue");
    private static final double HIDE_AT = 8, SHOW_AT = 18;
    private static int nextLog = (int) HIDE_AT;
    private static boolean hidden, shown;
    private static int framesAfter;

    private QueueCheck() {
    }

    static void frame(double sec, long frameNs) {
        if (!hidden && sec > HIDE_AT) {
            hidden = true;
            Configs.Visuals.ENABLE_SCHEMATIC_OVERLAY.setBooleanValue(false);
        }
        if (hidden && !shown && sec > nextLog) {
            SwiftBench.LOG.info("SWIFTBENCH queue hidden for {} s: {} overlays waiting", nextLog - (int) HIDE_AT, waiting());
            nextLog += 2;
        }
        if (!shown && sec > SHOW_AT) {
            shown = true;
            Configs.Visuals.ENABLE_SCHEMATIC_OVERLAY.setBooleanValue(true);
        } else if (shown && framesAfter < 3) {
            SwiftBench.LOG.info("SWIFTBENCH queue frame {} after showing it again: {} ms", ++framesAfter, frameNs / 1_000_000);
        }
    }

    private static int waiting() {
        try {
            Object draw = SwiftBench.field(LitematicaRenderer.getInstance().getWorldRenderer(), "chunkRenderBatchDrawSimple");
            return ((Collection<?>) SwiftBench.field(draw, "overlayQueue")).size();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
