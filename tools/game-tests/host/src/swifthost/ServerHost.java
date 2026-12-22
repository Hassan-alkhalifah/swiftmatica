package swifthost;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Test-only: turns a single-player game into a server for one other game on this PC. It listens on the loopback address only and
 * runs the commands that the test writes into a file, one per line.
 */
public final class ServerHost implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("SWIFTHOST");
    private static final int PORT = Integer.getInteger("swifthost.port", 25599);
    private static final Path CONSOLE = Path.of(System.getProperty("swifthost.console"));
    private static final long POLL_MS = 50;

    private boolean open;
    private int linesDone;

    @Override
    public void onInitializeClient() {
        Thread thread = new Thread(this::watch, "swifthost");
        thread.setDaemon(true);
        thread.start();
    }

    private void watch() {
        while (true) {
            try {
                Thread.sleep(POLL_MS);
                Minecraft mc = Minecraft.getInstance();
                IntegratedServer server = mc == null ? null : mc.getSingleplayerServer();
                if (server == null || server.getPlayerList() == null || server.getPlayerList().getPlayers().isEmpty()) continue;
                if (!open) {
                    open = true;
                    server.execute(() -> listen(server));
                }
                runNewCommands(server);
            } catch (InterruptedException e) {
                return;
            } catch (IOException | RuntimeException e) {
                LOG.error("SWIFTHOST failed", e);
            }
        }
    }

    private static void listen(IntegratedServer server) {
        // The test game has no account, so the server must not ask Mojang about it. Nobody else can reach this port.
        server.setUsesAuthentication(false);
        try {
            server.getConnection().startTcpServerListener(InetAddress.getLoopbackAddress(), PORT);
            LOG.info("SWIFTHOST ready on port {}", PORT);
        } catch (IOException e) {
            LOG.error("SWIFTHOST could not listen", e);
        }
    }

    private void runNewCommands(IntegratedServer server) throws IOException {
        if (!Files.exists(CONSOLE)) return;
        String text = Files.readString(CONSOLE);
        List<String> lines = text.substring(0, text.lastIndexOf('\n') + 1).lines().toList();
        List<String> fresh = lines.subList(Math.min(linesDone, lines.size()), lines.size());
        linesDone = lines.size();
        if (fresh.isEmpty()) return;
        server.execute(() -> fresh.forEach(line -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), line)));
    }
}
