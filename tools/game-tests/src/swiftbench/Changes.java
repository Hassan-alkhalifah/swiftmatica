package swiftbench;

import com.mojang.blaze3d.platform.NativeImage;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.malilib.gui.Message;
import fi.dy.masa.malilib.gui.interfaces.IMessageConsumer;
import fi.dy.masa.malilib.util.LayerMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Changes the build while kept models are on, then compares the kept picture with the old way's picture. */
final class Changes {
    static final boolean ON = Boolean.getBoolean("swiftbench.changes");
    static final String[] STEPS = System.getProperty("swiftbench.steps", "start,oneLayer,below,allLayers,move,rotate,mirror,disabled,enabled,"
            + "placed,removed,light").split(",");
    private static final double RELOAD = 14;
    private static final double STEP = 4.0;
    private static final IMessageConsumer QUIET = new IMessageConsumer() {
        @Override public void addMessage(Message.MessageType type, String text, Object... args) {}
        @Override public void addMessage(Message.MessageType type, int time, String text, Object... args) {}
    };
    private static int acted = -1, taken = -1;
    private static List<BlockPos> chests = List.of();

    static double seconds() { return STEPS.length * STEP + 1 + (STEPS[STEPS.length - 1].equals("reload") ? RELOAD : 0); }

    static void frame(Minecraft mc, double sec, float yaw) {
        if (acted < 0) {
            if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
            var server = mc.getSingleplayerServer();
            server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tick freeze"));
        }
        mc.player.setYRot(yaw + 320f);
        mc.player.setXRot(-10f);
        // Reloading textures takes longer than the other steps.
        int step = Math.min(STEPS.length - 1, (int) (sec / STEP));
        double in = sec - step * STEP - (STEPS[step].equals("reload") ? RELOAD : 0);
        if (step != acted) {
            acted = step;
            PictureCheck.set(true);
            act(mc, STEPS[step]);
        }
        PictureCheck.set(in < 2.6);
        int shot = in > 3.8 ? 2 : in > 3.2 ? 1 : in > 2.4 && in < 2.6 ? 0 : -1;
        if (shot < 0 || taken >= step * 3 + shot) return;
        taken = step * 3 + shot;
        if (shot == 0) SwiftBench.LOG.info("SWIFTBENCH v{} {} {}", step, STEPS[step], SwiftBench.keptNow());
        String name = String.format("v%02d-%s.png", step, new String[] {"on", "offA", "offB"}[shot]);
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), (NativeImage image) -> PictureCheck.save(image, mc.gameDirectory.toPath().resolve("pics").resolve(name)));
    }

    private static void act(Minecraft mc, String what) {
        var range = DataManager.getRenderLayerRange();
        SchematicPlacement placement = DataManager.getSchematicPlacementManager().getAllSchematicsPlacements().getFirst();
        int y = SwiftBench.placedAt.getY();
        switch (what) {
            case "oneLayer" -> { range.setLayerMode(LayerMode.SINGLE_LAYER); range.setLayerSingle(nearest(mc).getFirst().getY()); }
            case "below" -> { range.setLayerMode(LayerMode.ALL_BELOW); range.setLayerBelow(y + 9); }
            case "allLayers" -> range.setLayerMode(LayerMode.ALL);
            case "move" -> placement.setOrigin(placement.getOrigin().offset(3, 1, 5), text -> {});
            case "rotate" -> placement.setRotation(Rotation.CLOCKWISE_90, QUIET);
            case "mirror" -> {
                placement.setRotation(Rotation.NONE, QUIET);
                placement.setMirror(Mirror.LEFT_RIGHT, QUIET);
            }
            case "disabled" -> placement.toggleEnabled();
            case "enabled" -> {
                placement.toggleEnabled();
                placement.setMirror(Mirror.NONE, QUIET);
            }
            case "placed" -> {
                // The player builds the nearest containers for real, so the schematic must stop drawing them.
                chests = nearest(mc).subList(0, 60);
                var world = SchematicWorldHandler.getSchematicWorld();
                var states = chests.stream().map(world::getBlockState).toList();
                var server = mc.getSingleplayerServer();
                server.execute(() -> { for (int i = 0; i < states.size(); i++) server.overworld().setBlock(chests.get(i), states.get(i), 2); });
            }
            case "removed" -> {
                var server = mc.getSingleplayerServer();
                server.execute(() -> { for (BlockPos pos : chests) server.overworld().setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2); });
            }
            case "light" -> Configs.Visuals.RENDER_FAKE_LIGHTING_LEVEL.setIntegerValue(5);
            case "reload" -> mc.reloadResourcePacks();
            case "shadersOn" -> shaders(true);
            case "shadersOff" -> shaders(false);
            default -> {}
        }
    }

    /** Needs Iris and SHADER. */
    private static void shaders(boolean on) {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object config = api.getMethod("getConfig").invoke(api.getMethod("getInstance").invoke(null));
            Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig").getMethod("setShadersEnabledAndApply", boolean.class).invoke(config, on);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<BlockPos> nearest(Minecraft mc) {
        var world = SchematicWorldHandler.getSchematicWorld();
        List<BlockPos> all = new ArrayList<>();
        for (int x = -6; x <= 12; x++) for (int z = -6; z <= 12; z++) {
            for (BlockEntity b : world.getChunk(x, z).getBlockEntities().values()) {
                if (b.getBlockState().getBlock() instanceof net.minecraft.world.level.block.ChestBlock) all.add(b.getBlockPos().immutable());
            }
        }
        all.sort(Comparator.comparingDouble(p -> p.distSqr(mc.player.blockPosition())));
        return all;
    }
}
