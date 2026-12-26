// SPDX-License-Identifier: LGPL-3.0-only
// Test code that runs inside Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.world.level.block.state.BlockState;
import swiftmatica.mesh.OverlayModels;
import com.mojang.blaze3d.vertex.MeshData;
import fi.dy.masa.litematica.config.Configs;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.render.LitematicaRenderer;
import fi.dy.masa.litematica.render.schematic.buffers.MeshDataSchematic;
import fi.dy.masa.malilib.config.IConfigBoolean;
import fi.dy.masa.malilib.util.LayerMode;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import swiftmatica.mixin.MeshWorldAccess;

/** Builds columns with the background code and with Litematica's own code and compares the raw vertices. */
public final class MeshCheck {
    public static final boolean ON = Boolean.getBoolean("swiftbench.mesh");
    private static final Logger LOG = LoggerFactory.getLogger("SWIFTBENCH");
    private static final Map<String, Runnable> VARIANTS = new LinkedHashMap<>();
    private static final Map<IConfigBoolean, Boolean> BEFORE = new HashMap<>();
    private static final int STEP = 12;
    /** Pretends that Iris is drawing the level while the background threads build, which happens at random in a real game. */
    private static final boolean IRIS_DRAWING = Boolean.getBoolean("swiftbench.irisDrawing");
    /** Shared by all variants, as in the mod, where it lives until the renderer is reset. */
    private static final class Shared {
        // In its own class, because every run loads MeshCheck and version 1 of the mod has no OverlayModels.
        private static final OverlayModels<BlockState, BlockStateModel> OVERLAY_MODELS = new OverlayModels<>();
    }
    private static List<String> names;
    private static final Set<String> seen = new HashSet<>();
    private static int next;
    private static int wrongTotal;
    private static int quadsTotal;

    private static void variant(String name, Object... settings) {
        VARIANTS.put(name, () -> {
            for (int i = 0; i < settings.length; i += 2) {
                IConfigBoolean c = (IConfigBoolean) settings[i];
                BEFORE.putIfAbsent(c, c.getBooleanValue());
                c.setBooleanValue((Boolean) settings[i + 1]);
            }
        });
    }

    static {
        variant("default");
        variant("no overlay", Configs.Visuals.ENABLE_SCHEMATIC_OVERLAY, false);
        variant("overlay culling off", Configs.Visuals.ENABLE_SCHEMATIC_OVERLAY_CULLING, false);
        variant("overlay sides off", Configs.Visuals.SCHEMATIC_OVERLAY_ENABLE_SIDES, false);
        variant("overlay outlines off", Configs.Visuals.SCHEMATIC_OVERLAY_ENABLE_OUTLINES, false);
        variant("model sides off", Configs.Visuals.SCHEMATIC_OVERLAY_MODEL_SIDES, false);
        variant("model outline off", Configs.Visuals.SCHEMATIC_OVERLAY_MODEL_OUTLINE, false);
        variant("reduced inner sides", Configs.Visuals.OVERLAY_REDUCED_INNER_SIDES, true);
        variant("through blocks", Configs.Visuals.SCHEMATIC_OVERLAY_RENDER_THROUGH, true);
        variant("translucent", Configs.Visuals.RENDER_BLOCKS_AS_TRANSLUCENT, true);
        variant("translucent inner", Configs.Visuals.RENDER_BLOCKS_AS_TRANSLUCENT, true, Configs.Visuals.RENDER_TRANSLUCENT_INNER_SIDES, true);
        variant("translucent no resort", Configs.Visuals.RENDER_BLOCKS_AS_TRANSLUCENT, true, Configs.Visuals.RENDER_ENABLE_TRANSLUCENT_RESORTING, false);
        variant("colliding", Configs.Visuals.RENDER_COLLIDING_SCHEMATIC_BLOCKS, true);
        variant("modern ao", Configs.Visuals.RENDER_AO_MODERN_ENABLE, true);
        variant("real light", Configs.Visuals.ENABLE_SCHEMATIC_FAKE_LIGHTING, false);
        variant("real light, modern ao", Configs.Visuals.ENABLE_SCHEMATIC_FAKE_LIGHTING, false, Configs.Visuals.RENDER_AO_MODERN_ENABLE, true);
        variant("no fluids", Configs.Visuals.ENABLE_SCHEMATIC_FLUIDS, false);
        variant("ignore existing fluids", Configs.Visuals.IGNORE_EXISTING_FLUIDS, true);
        variant("ignore existing blocks", Configs.Visuals.IGNORE_EXISTING_BLOCKS, true);
        variant("ignore crop age", Configs.Visuals.IGNORE_CROP_AGE, true);
        variant("different blocks", Configs.Generic.ENABLE_DIFFERENT_BLOCKS, true);
        VARIANTS.put("one layer", () -> { DataManager.getRenderLayerRange().setLayerMode(LayerMode.SINGLE_LAYER); DataManager.getRenderLayerRange().setLayerSingle(-50); });
        VARIANTS.put("all below", () -> { DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL_BELOW); DataManager.getRenderLayerRange().setLayerBelow(-41); });
        VARIANTS.put("all below, translucent inner", () -> { VARIANTS.get("translucent inner").run(); DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL_BELOW); DataManager.getRenderLayerRange().setLayerBelow(-41); });
    }

    /** One settings variant per frame. @return true when finished */
    public static boolean frame(Minecraft mc) {
        if (names == null) {
            // "1/3" runs every third variant starting at the first, so several games can share the work.
            String[] share = System.getProperty("swiftbench.share", "1/1").split("/");
            names = new ArrayList<>();
            int i = 0;
            for (String name : VARIANTS.keySet()) if (i++ % Integer.parseInt(share[1]) == Integer.parseInt(share[0]) - 1) names.add(name);
        }
        if (next == names.size()) {
            LOG.info("SWIFTBENCH mesh TOTAL quads={} wrongBuffers={}", quadsTotal, wrongTotal);
            next++;
        }
        if (next > names.size()) return true;
        String name = names.get(next);
        VARIANTS.get(name).run();
        try {
            compare(mc, name, next);
        } catch (Exception e) {
            LOG.error("SWIFTBENCH mesh {} FAILED", name, e);
            wrongTotal++;
        } finally {
            BEFORE.forEach(IConfigBoolean::setBooleanValue);
            BEFORE.clear();
            DataManager.getRenderLayerRange().setLayerMode(LayerMode.ALL);
            next++;
        }
        return false;
    }

    private static void compare(Minecraft mc, String name, int index) throws Exception {
        var world = LitematicaRenderer.getInstance().getWorldRenderer();
        var all = new ArrayList<>(((MeshWorldAccess) world).swiftmatica$columns().chunkRenderers.values());
        all.sort(java.util.Comparator.comparingLong(r -> r.getChunkPos().pack()));
        var camera = mc.gameRenderer.mainCamera().position();
        List<ChunkRendererSchematicVbo> chosen = new ArrayList<>();
        List<ColumnInput> inputs = new ArrayList<>();
        long snapshot = 0;
        // Every column with the default settings, every sixth one (always others) with the special settings.
        boolean every = name.equals("default");
        for (int i = every ? 0 : index % STEP; i < all.size(); i += every ? 2 : STEP) {
            ColumnTicket ticket = new ColumnTicket(all.get(i));
            if (!ticket.available()) continue;
            long t = System.nanoTime();
            inputs.add(ticket.snapshot(camera, Shared.OVERLAY_MODELS));
            snapshot += System.nanoTime() - t;
            chosen.add(all.get(i));
        }
        int wrong = 0, order = 0, sorted = 0, buffers = 0, quads = 0, entities = 0, linesBefore = 0, linesNow = 0;
        int facesBefore = 0, facesNow = 0;
        long original = 0;
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            List<Future<ColumnMesh>> meshes = new ArrayList<>();
            irisDrawing(IRIS_DRAWING);
            for (ColumnInput input : inputs) meshes.add(pool.submit(() -> ColumnMesh.build(input, () -> false)));
            if (IRIS_DRAWING) for (var mesh : meshes) mesh.get();
            irisDrawing(false);
            for (int i = 0; i < chosen.size(); i++) {
                long t = System.nanoTime();
                try (ColumnMesh old = ColumnMesh.retry(chosen.get(i), camera); ColumnMesh fresh = meshes.get(i).get()) {
                    original += System.nanoTime() - t;
                    var a = old.data.getMeshDataCache();
                    var b = fresh.data.getMeshDataCache();
                    for (var layer : ChunkRenderLayers.BLOCK_RENDER_LAYERS) {
                        int r = same(a.getMeshDataOrNull(layer), b.getMeshDataOrNull(layer));
                        buffers++; if (r == 2) wrong++; if (r == 1) order++; if (r == 3) sorted++;
                        quads += count(a.getMeshDataOrNull(layer));
                        if (r != 0) LOG.info("SWIFTBENCH mesh {} {} {} differs ({}) {} vs {} quads", name, chosen.get(i).getChunkPos(), layer, r, count(a.getMeshDataOrNull(layer)), count(b.getMeshDataOrNull(layer)));
                    }
                    for (var type : ChunkRenderLayers.TYPES) {
                        MeshData x = a.getMeshDataOrNull(type), y = b.getMeshDataOrNull(type);
                        int r;
                        if (type == OverlayRenderType.QUAD && x != null && y != null) {
                            facesBefore += count(x);
                            facesNow += count(y);
                            String problem = SameFaces.difference(x.vertexBuffer(), y.vertexBuffer());
                            if (problem == null && !inputs.get(i).options.mergeFaces()
                                    && !x.vertexBuffer().equals(y.vertexBuffer())) problem = "unmerged bytes differ";
                            if (problem != null) LOG.info("SWIFTBENCH mesh {} {} faces: {}", name, chosen.get(i).getChunkPos(), problem);
                            r = problem == null ? 0 : 2;
                        } else if (type == OverlayRenderType.FAKE_OUTLINE && x != null && y != null && inputs.get(i).options.mergeOutlines()
                                && !name.equals("reduced inner sides")) {
                            linesBefore += count(x);
                            linesNow += count(y);
                            String problem = SameLines.difference(x.vertexBuffer(), y.vertexBuffer());
                            if (problem != null) LOG.info("SWIFTBENCH mesh {} {} outlines: {}", name, chosen.get(i).getChunkPos(), problem);
                            r = problem == null ? 0 : 2;
                        } else {
                            r = same(x, y);
                        }
                        buffers++; if (r == 2) wrong++; if (r == 1) order++; if (r == 3) sorted++;
                        quads += count(a.getMeshDataOrNull(type));
                        if (r != 0) LOG.info("SWIFTBENCH mesh {} {} {} differs ({}) {} vs {}", name, chosen.get(i).getChunkPos(), type, r, count(a.getMeshDataOrNull(type)), count(b.getMeshDataOrNull(type)));
                    }
                    if (!old.overlays.equals(fresh.overlays)) { wrong++; LOG.info("SWIFTBENCH mesh {} overlays {} vs {}", name, old.overlays, fresh.overlays); }
                    Set<BlockPos> had = new HashSet<>(), has = new HashSet<>();
                    a.getBlockEntities().forEach(e -> had.add(e.getBlockPos()));
                    a.getNoCullBlockEntities().forEach(e -> had.add(e.getBlockPos()));
                    var chunk = chosen.get(i).world.getChunk(chosen.get(i).getChunkPos().x(), chosen.get(i).getChunkPos().z());
                    for (BlockPos pos : fresh.entities) {
                        var e = chunk.getBlockEntity(pos);
                        if (e != null && world.getBlockEntityRenderer().getRenderer(e) != null) has.add(pos);
                    }
                    entities += had.size();
                    if (!had.equals(has)) { wrong++; LOG.info("SWIFTBENCH mesh {} {} containers {} vs {}", name, chosen.get(i).getChunkPos(), had.size(), has.size()); }
                }
            }
        } finally {
            pool.shutdown();
        }
        wrongTotal += wrong;
        quadsTotal += quads;
        LOG.info(String.format("SWIFTBENCH mesh %-28s columns=%d buffers=%d quads=%d containers=%d WRONG=%d otherOrder=%d otherSort=%d outlines=%d->%d faces=%d->%d | snapshot %.2f ms, original %.2f ms per column", name, chosen.size(), buffers, quads, entities, wrong, order, sorted, linesBefore, linesNow, facesBefore, facesNow, snapshot / 1e6 / Math.max(1, chosen.size()), original / 1e6 / Math.max(1, chosen.size())));
    }

    private static void irisDrawing(boolean on) throws ReflectiveOperationException {
        if (IRIS_DRAWING) Class.forName("net.irisshaders.iris.vertices.ImmediateState").getField("isRenderingLevel").setBoolean(null, on);
    }

    private static String format(MeshData mesh) { return ((MeshDataSchematic) mesh).getDrawStateFormat().toString(); }

    private static int count(MeshData mesh) { return mesh == null ? 0 : mesh.drawState().vertexCount() / 4; }

    /** 0 same bytes, 1 same quads in another order, 2 different, 3 same quads but another see-through sorting. */
    private static int same(MeshData a, MeshData b) {
        if (a == null || b == null) return a == b ? 0 : 2;
        byte[] x = bytes(a.vertexBuffer()), y = bytes(b.vertexBuffer());
        if (x.length == y.length && format(a).contains("Normal, LineWidth")) {
            // Byte 19 of a line vertex is padding after the three normal bytes; the game never writes it.
            for (int i = 19; i < x.length; i += 24) x[i] = y[i] = 0;
        }
        if (Arrays.equals(x, y)) return Arrays.equals(bytes(a.indexBuffer()), bytes(b.indexBuffer())) ? 0 : 3;
        if (x.length != y.length) return 2;
        int size = x.length / Math.max(1, count(a));
        int vertex = size / 4;
        int[] at = new int[vertex];
        for (int i = 0; i < x.length; i++) if (x[i] != y[i]) at[i % vertex]++;
        String where = format(a) + " differing bytes per position in a vertex: " + Arrays.toString(at);
        if (seen.add(where.replaceAll("[0-9]{2,}", "n"))) LOG.info("SWIFTBENCH mesh detail {}", where);
        return Arrays.equals(sorted(x, size), sorted(y, size)) ? 1 : 2;
    }

    private static String[] sorted(byte[] all, int size) {
        String[] quads = new String[all.length / size];
        for (int i = 0; i < quads.length; i++) quads[i] = new String(all, i * size, size, java.nio.charset.StandardCharsets.ISO_8859_1);
        Arrays.sort(quads);
        return quads;
    }

    private static byte[] bytes(ByteBuffer buffer) {
        if (buffer == null) return new byte[0];
        ByteBuffer copy = buffer.duplicate();
        byte[] out = new byte[copy.remaining()];
        copy.get(out);
        return out;
    }
}
