package swiftmatica.mixin;

import fi.dy.masa.litematica.world.SchematicEntityLookup;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.EntityAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import swiftmatica.Swiftmatica;
import swiftmatica.kept.ChunkContents;

/**
 * Litematica finds a chunk's entities by checking every entity of the schematic, for every visible chunk, every frame.
 * The chunk already has its own list of ids, so this looks those up directly, and only again after a change.
 */
@Mixin(value = SchematicEntityLookup.class, remap = false)
abstract class SchematicEntityLookupMixin<T extends EntityAccess> {

    @Shadow
    @Final
    private ConcurrentHashMap<Long, CopyOnWriteArrayList<UUID>> chunkMap;

    @Shadow
    public abstract T get(UUID uuid);

    @Unique
    private final ChunkContents<T> swiftmatica$found = new ChunkContents<>();

    @Inject(method = "getAllByChunk", at = @At("HEAD"), cancellable = true)
    private void swiftmatica$lookUpDirectly(ChunkPos pos, CallbackInfoReturnable<Iterable<T>> cir) {
        if (!Swiftmatica.config().optimizeDrawing()) {
            return;
        }
        CopyOnWriteArrayList<UUID> ids = chunkMap.get(pos.pack());
        if (ids == null || ids.isEmpty()) {
            cir.setReturnValue(Collections.emptyList());
            return;
        }
        cir.setReturnValue(swiftmatica$found.get(pos.pack(), () -> {
            List<T> found = new ArrayList<>(ids.size());
            for (UUID id : ids) {
                T entity = get(id);
                if (entity != null) {
                    found.add(entity);
                }
            }
            return found;
        }));
    }

    @Inject(method = {"put", "reset"}, at = {@At("HEAD"), @At("RETURN")})
    private void swiftmatica$forget(CallbackInfo ci) {
        swiftmatica$found.changed();
    }

    @Inject(method = {"remove", "removeByChunk"}, at = {@At("HEAD"), @At("RETURN")})
    private void swiftmatica$forgetRemoved(CallbackInfoReturnable<?> cir) {
        swiftmatica$found.changed();
    }
}
