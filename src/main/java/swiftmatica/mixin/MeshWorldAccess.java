package swiftmatica.mixin;

import fi.dy.masa.litematica.render.schematic.ChunkRenderDispatcherSchematic;
import fi.dy.masa.litematica.render.schematic.WorldRendererSchematic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = WorldRendererSchematic.class, remap = false)
public interface MeshWorldAccess {
    @Accessor("chunkRendererDispatcher")
    ChunkRenderDispatcherSchematic swiftmatica$columns();
}
