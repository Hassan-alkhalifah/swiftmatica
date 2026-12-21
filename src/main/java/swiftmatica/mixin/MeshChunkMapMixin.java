package swiftmatica.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fi.dy.masa.litematica.render.schematic.FastMeshing;
import fi.dy.masa.litematica.world.ChunkManagerSchematic;
import fi.dy.masa.litematica.world.ChunkSchematic;
import java.util.concurrent.ConcurrentHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import swiftmatica.Swiftmatica;

@Mixin(value = ChunkManagerSchematic.class, remap = false)
abstract class MeshChunkMapMixin {
    // Serialize only the map mutations with the final identity check and swap, never placement or GPU work.
    @WrapOperation(method = {"loadChunk", "replaceChunk"}, at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/ConcurrentHashMap;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object swiftmatica$replace(ConcurrentHashMap<?, ?> chunks, Object key, Object value,
            Operation<Object> original) {
        if (!Swiftmatica.config().backgroundMeshing()) return original.call(chunks, key, value);
        synchronized (FastMeshing.CHANGES) {
            Object previous = original.call(chunks, key, value);
            if (value instanceof ChunkSchematic chunk && previous != value) {
                FastMeshing.replaced(chunk.getPos().x(), chunk.getPos().z());
            }
            return previous;
        }
    }

    @WrapOperation(method = "unloadChunk", at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/ConcurrentHashMap;remove(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object swiftmatica$remove(ConcurrentHashMap<?, ?> chunks, Object key, Operation<Object> original) {
        if (!Swiftmatica.config().backgroundMeshing()) return original.call(chunks, key);
        synchronized (FastMeshing.CHANGES) {
            Object removed = original.call(chunks, key);
            if (removed instanceof ChunkSchematic chunk) FastMeshing.replaced(chunk.getPos().x(), chunk.getPos().z());
            return removed;
        }
    }
}
