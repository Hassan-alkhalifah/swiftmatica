package swiftmatica.mixin;

import fi.dy.masa.litematica.render.schematic.upload.ChunkRenderGpuDispatcher;
import fi.dy.masa.litematica.render.schematic.upload.ChunkRenderGpuUploader;
import java.util.concurrent.ConcurrentHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ChunkRenderGpuDispatcher.class, remap = false)
public interface UploaderMapAccess {
    @Accessor("uploaders")
    ConcurrentHashMap<Long, ChunkRenderGpuUploader> swiftmatica$uploaders();
}
