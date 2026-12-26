package swiftmatica;

import fi.dy.masa.litematica.render.schematic.FastMeshing;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import swiftmatica.draw.WarmUp;
import swiftmatica.kept.KeptModels;

public final class Swiftmatica implements ClientModInitializer {

    public static final String MOD_ID = "swiftmatica";
    public static final Logger LOGGER = LoggerFactory.getLogger("Swiftmatica");

    private static volatile FastLoadConfig config = FastLoadConfig.DEFAULTS;
    private static SchematicUpgrader upgrader;
    private static Thread upgraderThread;

    /** Read by the renderer mixin every frame, so it must stay cheap. */
    public static FastLoadConfig config() {
        return config;
    }

    @Override
    public void onInitializeClient() {
        Path configDir = FabricLoader.getInstance().getConfigDir();
        config = FastLoadConfigFile.loadOrCreate(configDir.resolve(MOD_ID + ".properties"), LOGGER);
        LOGGER.info("Settings: upgradeOldSchematics={}, keepBackups={}, scanIntervalSeconds={}, renderBudgetMs={}, optimizeDrawing={}, keepModels={}, "
                        + "backgroundMeshing={}, backgroundLoading={}",
                config.upgradeOldSchematics(), config.keepBackups(), config.scanIntervalSeconds(), config.renderBudgetMs(),
                config.optimizeDrawing(), config.keepModels(), config.backgroundMeshing(),
                config.backgroundLoading());
        KeptModels.register();
        WarmUp.register();
        BackgroundLoad.register();
        // Litematica reads its own config during game start-up, so the schematics folder is only known afterwards.
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> startUpgrader(configDir.resolve(MOD_ID)));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> stopUpgrader());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> FastMeshing.stop());
    }

    private static void startUpgrader(Path stateDir) {
        if (!config.upgradeOldSchematics() || upgraderThread != null) {
            return;
        }
        upgrader = new SchematicUpgrader(config, stateDir, LOGGER, () -> Minecraft.getInstance().level != null);
        upgraderThread = new UpgraderThread(upgrader, "Swiftmatica-Upgrader", Thread.MIN_PRIORITY, false);
        upgraderThread.start();
    }

    private static void stopUpgrader() {
        if (upgrader != null) {
            upgrader.stop();
            upgraderThread.interrupt();
        }
    }
}
