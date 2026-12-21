package swiftmatica.kept;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;

/** Finished vertices on the graphics card that share one render type. */
record KeptPart(RenderType type, GpuBuffer vertices, int indexCount) implements AutoCloseable {

    @Override
    public void close() {
        vertices.close();
    }
}
