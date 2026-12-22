// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.render.schematic.upload.ChunkRenderGpuDispatcher;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacementManager.PlacementPart;
import fi.dy.masa.litematica.world.ChunkSchematic;
import fi.dy.masa.litematica.world.ChunkSchematicState;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import swiftmatica.mesh.OverlayModels;
import swiftmatica.mixin.MeshWorldAccess;

/** Kept on the owner side of the queue. A replacement can have the same coordinates and game tick. */
final class ColumnTicket {
    private final ChunkRendererSchematicVbo renderer;
    private final ChunkPos pos;
    private final BlockPos origin;
    private final ChunkRenderGpuDispatcher gpu;
    private final List<PlacementPart> parts;
    private final ChunkSchematic[] schematic = new ChunkSchematic[9];
    private final LevelChunk[] actual = new LevelChunk[9];
    final ClientLevel level;
    final MeshOptions options;
    private Vec3 camera;
    volatile boolean retired;

    ColumnTicket(ChunkRendererSchematicVbo renderer) {
        this.renderer = renderer;
        level = Minecraft.getInstance().level;
        origin = renderer.getOrigin().immutable();
        pos = renderer.getChunkPos();
        gpu = renderer.worldRenderer.getChunkRendererGpuDispatcher();
        parts = List.copyOf(placements());
        options = MeshOptions.capture();
        if (level != null) {
            for (int i = 0; i < 9; i++) {
                int x = pos.x() + i % 3 - 1, z = pos.z() + i / 3 - 1;
                schematic[i] = renderer.world.getChunkSource().getChunkIfExists(x, z);
                actual[i] = level.getChunk(x, z);
            }
        }
    }

    static boolean attached(ChunkRendererSchematicVbo renderer) {
        var dispatcher = ((MeshWorldAccess) renderer.worldRenderer).swiftmatica$columns();
        return dispatcher != null && dispatcher.world == renderer.world
                && dispatcher.chunkRenderers.get(renderer.getChunkPos().pack()) == renderer;
    }

    private List<PlacementPart> placements() {
        return DataManager.getSchematicPlacementManager().getPlacementPartsInChunk(pos.x(), pos.z());
    }

    boolean available() {
        var center = schematic[4];
        // PlacementManagerTaskRebuild publishes a blank LOADED placeholder before swapping in its proto chunk.
        return level != null && gpu != null && center != null && !parts.isEmpty()
                && !(center.isEmpty() && center.getState() == ChunkSchematicState.LOADED);
    }

    boolean samples(int x, int z) {
        return Math.abs(pos.x() - x) <= 1 && Math.abs(pos.z() - z) <= 1;
    }

    ColumnInput snapshot(Vec3 camera, OverlayModels<BlockState, BlockStateModel> overlayModels) {
        this.camera = camera;
        var boxes = parts.stream().map(part -> part.bb).toList();
        return new ColumnInput(renderer, level, camera, options, boxes, overlayModels);
    }

    boolean moved(Vec3 current) {
        return camera != null && camera.distanceToSqr(current) > 1;
    }

    boolean valid() {
        if (retired || !available() || !attached(renderer)
                || level != Minecraft.getInstance().level || gpu != renderer.worldRenderer.getChunkRendererGpuDispatcher()
                || !origin.equals(renderer.getOrigin()) || !pos.equals(renderer.getChunkPos())
                || !parts.equals(placements()) || !options.equals(MeshOptions.capture())) return false;
        for (int i = 0; i < 9; i++) {
            int x = pos.x() + i % 3 - 1, z = pos.z() + i / 3 - 1;
            if (actual[i] != level.getChunk(x, z)) return false;
        }
        return sameChunks();
    }

    private boolean sameChunks() {
        if (retired) return false;
        for (int i = 0; i < 9; i++) {
            int x = pos.x() + i % 3 - 1, z = pos.z() + i / 3 - 1;
            if (schematic[i] != renderer.world.getChunkSource().getChunkIfExists(x, z)) return false;
        }
        return true;
    }

    boolean upload(ColumnMesh mesh) {
        if (!valid()) return false;
        try (var upload = new ColumnUpload(renderer, mesh)) {
            upload.stage(schematic[4], options.resort());
            synchronized (FastMeshing.CHANGES) {
                if (!valid()) return false;
                upload.install(gpu);
            }
            return true;
        }
    }
}
