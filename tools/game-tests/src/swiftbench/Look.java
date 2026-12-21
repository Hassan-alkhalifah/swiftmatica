package swiftbench;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** Pictures at fixed moments of a normal run. Uses nothing from the tested mod, so it also works without it. */
final class Look {
    static final boolean ON = Boolean.getBoolean("swiftbench.look");
    private static final double[] SECONDS = {3.8, 13.0, 19.0};
    private static int taken;

    static void frame(Minecraft mc, double sinceLoad) {
        if (taken >= SECONDS.length || sinceLoad < SECONDS[taken]) return;
        Path file = mc.gameDirectory.toPath().resolve("pics").resolve("look-" + taken++ + ".png");
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                Files.createDirectories(file.getParent());
                image.writeToFile(file);
            } catch (IOException e) {
                SwiftBench.LOG.error("SWIFTBENCH look", e);
            }
        });
    }
}
