// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import org.joml.Matrix4f;

/** One overlay buffer that waits for its draw. Lives here because Litematica's buffers cannot be read from other packages. */
public record OverlayDraw(OverlayRenderType type, RenderPipeline pipeline, GpuBuffer vertices, GpuBuffer indices, IndexType indexType,
        int indexCount, Matrix4f view) {
    public static OverlayDraw of(OverlayRenderType type, RenderPipeline pipeline, ChunkRenderGpuBuffers buffers, Matrix4f view) {
        return new OverlayDraw(type, pipeline, buffers.getVertexBuffer(), buffers.getIndexBuffer(), buffers.getIndexType(),
                buffers.getIndexCount(), view);
    }
}
