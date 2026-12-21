// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import swiftmatica.compat.IrisThreads;

/** One owner until publication. The renderer keeps draw metadata and sort state after upload. */
final class ColumnMesh implements AutoCloseable {
    private final ChunkRenderDispatcherBuffers pack = new ChunkRenderDispatcherBuffers();
    final List<BlockPos> entities = new ArrayList<>();
    final EnumSet<OverlayRenderType> overlays = EnumSet.noneOf(OverlayRenderType.class);
    ChunkRenderDataSchematic data = new ChunkRenderDataSchematic();
    boolean installed;

    static ColumnMesh build(ColumnInput input, BooleanSupplier cancelled) {
        IrisThreads.useNormalVertices();
        ColumnMesh mesh = new ColumnMesh();
        try {
            new ColumnBuilder(input, mesh).build(cancelled);
            return mesh;
        } catch (Throwable failure) {
            mesh.close();
            throw failure;
        }
    }

    /** Even a synchronous retry must leave the live VBO and uploader untouched on failure. */
    static ColumnMesh retry(ChunkRendererSchematicVbo renderer, Vec3 camera) {
        ColumnMesh mesh = new ColumnMesh();
        try {
            var detached = new ChunkRendererSchematicVbo(renderer.world, renderer.worldRenderer);
            detached.position.set(renderer.getOrigin());
            detached.chunkPosition = renderer.getChunkPos();
            var task = detached.makeCompileTaskChunkSchematic(() -> camera);
            task.setStatus(ChunkRenderTaskSchematic.Status.COMPILING);
            detached.rebuildChunk(task, mesh.pack);
            mesh.data = detached.getChunkRenderData();
            mesh.overlays.addAll(detached.getOverlayTypes());
            return mesh;
        } catch (Throwable failure) {
            mesh.close();
            throw failure;
        }
    }

    BufferBuilder blocks(ChunkSectionLayer layer) {
        if (!data.isBlockLayerStarted(layer)) data.setBlockLayerStarted(layer);
        return pack.getBuilder(layer);
    }

    BufferBuilder overlay(OverlayRenderType type) {
        if (!data.isOverlayTypeStarted(type)) data.setOverlayTypeStarted(type);
        return pack.getBuilder(type);
    }

    void finish(ColumnInput input, VisGraph graph) {
        var cache = data.getMeshDataCache();
        var layers = EnumSet.noneOf(ChunkSectionLayer.class);
        for (var layer : ChunkRenderLayers.BLOCK_RENDER_LAYERS) {
            if (!data.isBlockLayerStarted(layer)) continue;
            MeshData mesh = pack.getBuilder(layer).build();
            if (mesh == null) {
                data.setBlockLayerUnused(layer);
                continue;
            }
            cache.saveMeshData(layer, mesh);
            data.setBlockLayerUsed(layer);
            layers.add(layer);
            if (layer == ChunkSectionLayer.TRANSLUCENT && input.options.resort()) {
                Vec3 eye = input.camera.subtract(input.origin.getX(), input.origin.getY(), input.origin.getZ());
                var sorter = VertexSorting.byDistance((float) eye.x, (float) eye.y, (float) eye.z);
                var sort = mesh.sortQuads(pack.allocatorCache().getAllocator(layer), sorter);
                cache.setTransparentSortingDataForBlockLayer(layer, Objects.requireNonNull(sort));
            }
        }
        for (var type : ChunkRenderLayers.TYPES) {
            if (!data.isOverlayTypeStarted(type)) continue;
            MeshData mesh = pack.getBuilder(type).build();
            if (mesh == null) {
                data.setOverlayTypeUnused(type);
                continue;
            }
            cache.saveMeshData(type, mesh);
            data.setOverlayTypeUsed(type);
            overlays.add(type);
        }
        cache.updateVisibility(graph);
        cache.compileLayerDrawStates(layers);
        cache.compileOverlayDrawStates(overlays);
    }

    @Override
    public void close() {
        try {
            if (!installed) data.clearAll();
        } finally {
            // discard()/reset() alone keep the native allocation. A partial builder need not be built to free it.
            pack.allocatorCache().closeAll();
        }
    }
}
