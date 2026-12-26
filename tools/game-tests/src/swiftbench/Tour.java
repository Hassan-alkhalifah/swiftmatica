package swiftbench;

import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.world.SchematicWorldHandler;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Close-up camera places: item frames with different items, and containers of different kinds. */
final class Tour {
    static final String SCENE = System.getProperty("swiftbench.scene", "far");
    static final boolean ZOO = SCENE.equals("zoo");
    private static final BlockPos ZOO_AT = new BlockPos(40, -58, 40);

    record Stop(String name, Vec3 eye, Vec3 target) {}

    static List<Stop> stops() {
        if (SCENE.equals("far")) return List.of();
        List<Stop> stops = new ArrayList<>();
        if (ZOO) {
            // The schematic is placed at the player's block (8, y, 8); rows are 2 apart and 26 long.
            for (int x = 3; x < 27; x += 6) {
                stops.add(new Stop("zoo-front-" + x, new Vec3(8 + x, y0() + 4.5, 8 - 5), new Vec3(8 + x, y0() + 1.5, 8 + 4)));
                stops.add(new Stop("zoo-back-" + x, new Vec3(8 + x + 2, y0() + 6, 8 + 17), new Vec3(8 + x, y0() + 1.5, 8 + 4)));
                stops.add(new Stop("zoo-wall-" + x, new Vec3(8 + x, y0() + 2.5, 8 + 7), new Vec3(8 + x, y0() + 2.5, 8 + 12)));
            }
            return stops;
        }
        if (SCENE.equals("lines")) {
            // Inside the build, where outlines pass right through the camera, run level with it or are seen from their end.
            var random = new java.util.Random(Long.getLong("swiftbench.seed", 1));
            double[] pitches = {0, 0.4, -0.7, 3, -12, 30, -60, 89};
            for (int i = 0; i < 24; i++) {
                double yaw = i % 3 == 0 ? Math.PI / 2 * random.nextInt(4) + 0.002 * random.nextInt(4) : random.nextDouble() * 2 * Math.PI;
                double pitch = Math.toRadians(pitches[i % pitches.length]);
                double height = random.nextInt(22) + (i % 2 == 0 ? 0 : random.nextDouble());
                Vec3 eye = new Vec3(8 + random.nextInt(80) + (i % 4 == 0 ? 0 : random.nextDouble()), y0() + 1 + height, 8 + random.nextInt(80) + random.nextDouble());
                stops.add(new Stop("lines-" + i, eye, eye.add(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch))));
            }
            return stops;
        }
        if (SCENE.equals("level")) {
            // Floors and slopes seen at a flat angle, where the ground can hide the nearer half of an outline.
            // Each row: place in the build (x, y, z), yaw, pitch. The first is where the fault was seen on a server.
            double[][] places = {{73.332, 26.365, 47.332, 94.4, 5.7}, {33.4, 9, -45, -3.3, -12}, {33.4, 40, -30, -3.3, 8},
                    {73.3, 14, 47.3, 94.4, 4}, {47, 30, 47, 45, 20}, {47, 18, 20, 0, 9}, {16.792, 27.762, 48.212, 87.702, 4.233}, {19.582, 27.969, 48.100, 87.702, 4.233}, {26.558, 28.486, 47.820, 87.702, 4.233}, {17.0, 29.0, 46.0, 46.22, 22}};
            for (int i = 0; i < places.length; i++) {
                double[] at = places[i];
                double yaw = Math.toRadians(at[3]), pitch = Math.toRadians(at[4]);
                Vec3 eye = Vec3.atLowerCornerOf(SwiftBench.placedAt).add(at[0], at[1], at[2]);
                stops.add(new Stop("level-" + i, eye, eye.add(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch))));
            }
            return stops;
        }
        var world = SchematicWorldHandler.getSchematicWorld();
        Set<String> seen = new HashSet<>();
        int frames = 0, chests = 0;
        for (int cx = -6; cx <= 12; cx++) for (int cz = -6; cz <= 12; cz++) {
            for (Entity e : world.getEntitiesByChunk(cx, cz, x -> true)) {
                if (!(e instanceof ItemFrame f) || frames >= 14) continue;
                String item = BuiltInRegistries.ITEM.getKey(f.getItem().getItem()).getPath();
                if (!seen.add(item) || seen.size() % 3 != 0) continue;
                Direction d = f.getDirection();
                Vec3 at = f.position();
                stops.add(new Stop("frame-" + item, at.add(d.getStepX() * 2.2 + 0.3, d.getStepY() * 2.2 + 0.4, d.getStepZ() * 2.2 + 0.3), at));
                frames++;
            }
            for (BlockEntity b : world.getChunk(cx, cz).getBlockEntities().values()) {
                BlockState s = b.getBlockState();
                if (chests >= 10 || !(s.getBlock() instanceof ChestBlock || s.is(net.minecraft.tags.BlockTags.SHULKER_BOXES))) continue;
                Direction d = s.getBlock() instanceof ChestBlock ? s.getValue(ChestBlock.FACING) : Direction.UP;
                if (!seen.add(s.toString())) continue;
                Vec3 at = Vec3.atCenterOf(b.getBlockPos());
                stops.add(new Stop("box-" + BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath(), at.add(d.getStepX() * 2.6 + 0.4, d.getStepY() * 2.6 + 0.9, d.getStepZ() * 2.6 + 0.4), at));
                chests++;
            }
        }
        return stops;
    }

    private static double y0() { return SwiftBench.placedAt.getY(); }

    private static void run(MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
    }

    /** Builds one of everything in the real world, which is then turned into a schematic. */
    static void buildZoo(MinecraftServer server) {
        int x0 = ZOO_AT.getX(), y = ZOO_AT.getY(), z0 = ZOO_AT.getZ();
        run(server, "gamerule spawn_mobs false");
        List<String> blocks = new ArrayList<>(List.of("chest[facing=north]", "chest[facing=south]", "chest[facing=east]", "chest[facing=west]",
                "trapped_chest[facing=north]", "ender_chest[facing=north]", "ender_chest[facing=east]", "copper_chest[facing=north]", "exposed_copper_chest[facing=north]",
                "weathered_copper_chest[facing=north]", "oxidized_copper_chest[facing=north]", "waxed_copper_chest[facing=north]", "shulker_box[facing=up]"));
        for (int i = 0; i < blocks.size(); i++) run(server, "setblock " + (x0 + i * 2) + " " + y + " " + z0 + " minecraft:" + blocks.get(i));
        String[] colors = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
        String[] faces = {"up", "down", "north", "south", "east", "west"};
        for (int i = 0; i < 13; i++) run(server, "setblock " + (x0 + i * 2) + " " + (y + (i % 6 == 1 ? 1 : 0)) + " " + (z0 + 2) + " minecraft:" + colors[i] + "_shulker_box[facing=" + faces[i % 6] + "]");
        // Double chests, joined left and right, in all directions.
        String[][] doubles = {{"north", "right", "left", "1", "0"}, {"south", "left", "right", "1", "0"}, {"east", "right", "left", "0", "1"}, {"west", "left", "right", "0", "1"}};
        for (int i = 0; i < 4; i++) for (String kind : new String[] {"chest", "trapped_chest"}) {
            String[] d = doubles[i];
            int x = x0 + i * 6 + (kind.equals("chest") ? 0 : 3), z = z0 + 4;
            run(server, "setblock " + x + " " + y + " " + z + " minecraft:" + kind + "[facing=" + d[0] + ",type=" + d[1] + "]");
            run(server, "setblock " + (x + Integer.parseInt(d[3])) + " " + y + " " + (z + Integer.parseInt(d[4])) + " minecraft:" + kind + "[facing=" + d[0] + ",type=" + d[2] + "]");
        }
        String[] others = {"decorated_pot[facing=north]{sherds:[\"minecraft:angler_pottery_sherd\",\"minecraft:brick\",\"minecraft:heart_pottery_sherd\",\"minecraft:skull_pottery_sherd\"]}",
                "decorated_pot[facing=east]", "white_banner[rotation=3]{patterns:[{pattern:\"minecraft:creeper\",color:\"red\"}]}", "oak_sign[rotation=8]{front_text:{messages:[\"Hello\",\"zoo\",\"\",\"\"]}}",
                "player_head[rotation=4]", "skeleton_skull[rotation=2]", "bell[attachment=floor]", "enchanting_table", "conduit", "lectern[facing=north]", "dragon_head[rotation=0]", "end_portal_frame", "beacon"};
        for (int i = 0; i < others.length; i++) run(server, "setblock " + (x0 + i * 2) + " " + y + " " + (z0 + 7) + " minecraft:" + others[i]);
        // A wall of item frames facing north, two rows, plus frames on the floor.
        run(server, "fill " + x0 + " " + y + " " + (z0 + 12) + " " + (x0 + 26) + " " + (y + 4) + " " + (z0 + 12) + " minecraft:smooth_stone");
        String[] items = {"diamond_sword", "diamond_sword{ench}", "oak_log", "chest", "red_shulker_box", "white_stained_glass", "slime_block", "clock", "compass", "recovery_compass",
                "filled_map", "player_head", "skeleton_skull", "shield", "trident", "white_banner", "potion", "leather_chestplate", "enchanted_golden_apple", "bundle", "decorated_pot",
                "grass_block", "oak_leaves", "torch", "redstone", "ender_chest", "conduit"};
        for (int i = 0; i < items.length; i++) {
            String id = items[i].replace("{ench}", "");
            String extra = items[i].endsWith("{ench}") ? ",components:{\"minecraft:enchantments\":{\"minecraft:sharpness\":5}}" : "";
            frame(server, x0 + i, y + 1, z0 + 11, 2, i % 8, id, extra, "item_frame", "");
            frame(server, x0 + i, y + 3, z0 + 11, 2, (i + 3) % 8, id, extra, "glow_item_frame", i % 5 == 4 ? ",Invisible:1b" : "");
            run(server, "setblock " + (x0 + i) + " " + (y - 1) + " " + (z0 + 9) + " minecraft:smooth_stone");
            frame(server, x0 + i, y, z0 + 9, 1, i % 8, i % 4 == 3 ? null : id, extra, "item_frame", "");
        }
    }

    private static void frame(MinecraftServer server, int x, int y, int z, int facing, int rotation, String item, String extra, String type, String more) {
        run(server, "summon minecraft:" + type + " " + x + " " + y + " " + z + " {Facing:" + facing + "b,Fixed:1b,ItemRotation:" + rotation + "b" + more
                + (item == null ? "" : ",Item:{id:\"minecraft:" + item + "\",count:1" + extra + "}") + "}");
    }

    static LitematicaSchematic zooSchematic(Minecraft mc) {
        AreaSelection area = new AreaSelection();
        area.addSubRegionBox(new Box(ZOO_AT.offset(0, -1, 0), ZOO_AT.offset(26, 5, 12), "zoo"), false);
        LitematicaSchematic schematic = LitematicaSchematic.createFromWorld(mc.level, area, new LitematicaSchematic.SchematicSaveInfo(false, false), "bench", text -> SwiftBench.LOG.info("zoo {}", text));
        SwiftBench.LOG.info("SWIFTBENCH zoo schematic {}", schematic == null ? "FAILED" : schematic.getMetadata().getTotalBlocks() + " blocks");
        return schematic;
    }
}
