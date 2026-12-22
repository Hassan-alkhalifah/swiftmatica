// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import fi.dy.masa.litematica.render.schematic.buffers.ChunkRenderGpuBuffers;
import fi.dy.masa.litematica.render.schematic.upload.ChunkRenderGpuDispatcher;
import fi.dy.masa.litematica.render.schematic.upload.ChunkRenderGpuUploader;
import fi.dy.masa.litematica.world.ChunkSchematic;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import swiftmatica.mixin.UploaderMapAccess;

/** The staging uploader is never looked up by the draw loop until the whole column succeeds. */
final class ColumnUpload implements AutoCloseable {
    private final ChunkRendererSchematicVbo renderer;
    private final ColumnMesh mesh;
    private final ChunkRenderGpuUploader staged;
    private ChunkRenderGpuUploader previous;
    private ChunkRenderDataSchematic oldData;

    ColumnUpload(ChunkRendererSchematicVbo renderer, ColumnMesh mesh) {
        RenderSystem.assertOnRenderThread();
        this.renderer = renderer;
        this.mesh = mesh;
        staged = new ChunkRenderGpuUploader(renderer.world);
        var origin = renderer.getOrigin();
        staged.setPosition(origin.getX(), origin.getY(), origin.getZ());
    }

    void stage(ChunkSchematic chunk, boolean sort) {
        var data = mesh.data;
        var cache = data.getMeshDataCache();
        data.setOrigin(renderer.getOrigin().immutable());
        data.setPos(renderer.getChunkPos());
        data.setTimeBuilt(renderer.world.getGameTime());
        cache.setTimeBuilt(data.getTimeBuilt());
        resolveEntities(chunk, cache);
        for (var layer : ChunkRenderLayers.BLOCK_RENDER_LAYERS) {
            if (data.isBlockLayerEmpty(layer)) continue;
            try (var vertices = Objects.requireNonNull(cache.getMeshDataOrNull(layer))) {
                var buffers = upload(layer.label(), vertices, sort);
                staged.gpuBufferCache().saveBuffers(layer, buffers);
                cache.markVBOUploaded(layer);
                if (buffers.getIndexBuffer() != null) cache.markIBOUploaded(layer);
            }
        }
        for (var type : ChunkRenderLayers.TYPES) {
            if (data.isOverlayTypeEmpty(type)) continue;
            try (var vertices = Objects.requireNonNull(cache.getMeshDataOrNull(type))) {
                staged.gpuBufferCache().saveBuffers(type, upload(type.name(), vertices, false));
                cache.markVBOUploaded(type);
            }
        }
    }

    private void resolveEntities(ChunkSchematic chunk, ChunkMeshDataSchematic cache) {
        if (mesh.entities.isEmpty()) return;
        var dispatcher = renderer.worldRenderer.getBlockEntityRenderer();
        List<BlockEntity> normal = new ArrayList<>(), global = new ArrayList<>();
        for (var pos : mesh.entities) {
            var entity = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
            if (entity == null) {
                var state = chunk.getBlockState(pos);
                if (state.getBlock() instanceof EntityBlock block) {
                    entity = block.newBlockEntity(pos, state);
                    if (entity != null) chunk.addAndRegisterBlockEntity(entity);
                }
            }
            if (entity == null) continue;
            var handler = dispatcher.getRenderer(entity);
            if (handler != null) (handler.shouldRenderOffScreen() ? global : normal).add(entity);
        }
        cache.getBlockEntities().addAll(normal);
        cache.getNoCullBlockEntities().addAll(global);
    }

    // Same buffer usages as ChunkRenderGpuUploader's new-buffer path, with rollback between VBO and IBO creation.
    private static ChunkRenderGpuBuffers upload(String name, MeshData mesh, boolean sort) {
        var device = RenderSystem.getDevice();
        var state = mesh.drawState();
        var vertices = device.createBuffer(() -> "Schematic vertices " + name, GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, mesh.vertexBuffer());
        GpuBuffer indices = null;
        try {
            if (sort && mesh.indexBuffer() != null) {
                indices = device.createBuffer(() -> "Schematic indices " + name, GpuBuffer.USAGE_INDEX | GpuBuffer.USAGE_COPY_DST, mesh.indexBuffer());
            }
            return new ChunkRenderGpuBuffers(() -> name, vertices, indices, state.indexCount(), state.indexType());
        } catch (Throwable error) {
            vertices.close();
            if (indices != null) indices.close();
            throw error;
        }
    }

    void install(ChunkRenderGpuDispatcher gpu) {
        previous = ((UploaderMapAccess) gpu).swiftmatica$uploaders().put(renderer.getChunkPos().pack(), staged);
        oldData = renderer.chunkRenderData;
        renderer.existingOverlays.clear();
        renderer.existingOverlays.addAll(mesh.overlays);
        renderer.hasOverlay = !mesh.overlays.isEmpty();
        renderer.chunkRenderData = mesh.data;
        mesh.installed = true;
        ChunkRendererSchematicVbo.schematicRenderChunksUpdated++;
    }

    static void resort(ChunkRendererSchematicVbo renderer, Vec3 camera) {
        RenderSystem.assertOnRenderThread();
        var layer = ChunkSectionLayer.TRANSLUCENT;
        var sort = renderer.chunkRenderData.getMeshDataCache().getTransparentSortingDataForBlockLayer(layer);
        if (sort == null) return;
        var gpu = renderer.worldRenderer.getChunkRendererGpuDispatcher();
        var uploader = ((UploaderMapAccess) gpu).swiftmatica$uploaders().get(renderer.getChunkPos().pack());
        if (uploader == null || !uploader.hasBuffers(layer)) return;
        try (var allocator = new ByteBufferBuilder(4096);
                var result = sort.buildSortedIndexBuffer(allocator, uploader.createVertexSorter(camera, renderer.getOrigin()))) {
            if (result != null) uploader.uploadIndexByBlockLayer(layer, result);
        }
    }

    @Override
    public void close() {
        if (!mesh.installed) staged.clear();
        if (previous != null) previous.clear();
        if (oldData != null) oldData.clearAll();
    }
}
