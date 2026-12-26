package swiftmatica.kept;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.lwjgl.system.MemoryUtil;

/** Collects the vertices of many models and uploads them together, one buffer per render type. */
final class CellBuilder implements AutoCloseable {

    private static final int INITIAL_BYTES = 1 << 16;

    private static final class Part {
        private final ByteBufferBuilder memory = new ByteBufferBuilder(INITIAL_BYTES);
        private int indexCount;
    }

    private final BlockPos origin;
    private final Map<RenderType, Part> parts = new LinkedHashMap<>();
    private final Set<TextureAtlasSprite> sprites = new HashSet<>();
    private AABB bounds;

    CellBuilder(BlockPos origin) {
        this.origin = origin;
    }

    BlockPos origin() {
        return origin;
    }

    void append(RenderType type, MeshData mesh) {
        ByteBuffer vertices = mesh.vertexBuffer();
        Part part = parts.computeIfAbsent(type, t -> new Part());
        int size = vertices.remaining();
        MemoryUtil.memCopy(MemoryUtil.memAddress(vertices), part.memory.reserve(size), size);
        part.indexCount += mesh.drawState().indexCount();
    }

    void animate(Set<TextureAtlasSprite> animated) {
        sprites.addAll(animated);
    }

    void include(AABB box) {
        bounds = bounds == null ? box : bounds.minmax(box);
    }

    boolean isEmpty() {
        return parts.isEmpty();
    }

    KeptCell upload() {
        List<KeptPart> uploaded = new ArrayList<>(parts.size());
        try {
            for (Map.Entry<RenderType, Part> entry : parts.entrySet()) {
                try (ByteBufferBuilder.Result result = entry.getValue().memory.build()) {
                    if (result != null) {
                        GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "Kept schematic models",
                                GpuBuffer.USAGE_VERTEX, result.byteBuffer());
                        uploaded.add(new KeptPart(entry.getKey(), buffer, entry.getValue().indexCount));
                    }
                }
            }
            return new KeptCell(origin, bounds, uploaded, List.copyOf(sprites));
        } catch (RuntimeException e) {
            uploaded.forEach(KeptPart::close);
            throw e;
        }
    }

    @Override
    public void close() {
        parts.values().forEach(part -> part.memory.close());
        parts.clear();
    }
}
