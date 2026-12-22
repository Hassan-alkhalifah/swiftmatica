package swiftmatica.mixin;

import fi.dy.masa.litematica.render.schematic.cache.ChunkCacheSchematic;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ChunkCacheSchematic.class, remap = false)
public interface ChunkCacheAccess {
    @Accessor("chunkStartX")
    int swiftmatica$startX();

    @Accessor("chunkStartZ")
    int swiftmatica$startZ();

    @Accessor("chunkArray")
    LevelChunk[][] swiftmatica$chunks();
}
