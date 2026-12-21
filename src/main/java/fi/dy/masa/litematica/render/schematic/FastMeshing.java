// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import fi.dy.masa.litematica.config.Configs;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import swiftmatica.mesh.MeshQueue;
import swiftmatica.mesh.OverlayModels;

/** Placement threads may signal changes but never access the live renderer through a queue key. */
public final class FastMeshing implements MeshQueue.Driver<ChunkRendererSchematicVbo, ColumnMesh> {
    private static final Logger LOG = LoggerFactory.getLogger("Swiftmatica");
    public static final Object CHANGES = new Object();
    private static volatile FastMeshing active;
    private final ChunkRenderDispatcherLitematica dispatcher;
    private final Map<ChunkRendererSchematicVbo, ColumnTicket> tickets = new IdentityHashMap<>();
    private final Map<Long, ChunkRendererSchematicVbo> tracked = new HashMap<>();
    private final LinkedHashSet<ChunkRendererSchematicVbo> resorts = new LinkedHashSet<>();
    private final MeshQueue<ChunkRendererSchematicVbo, ColumnMesh> queue;
    private final OverlayModels<BlockState, BlockStateModel> overlayModels = new OverlayModels<>();
    private boolean refresh;

    private FastMeshing(ChunkRenderDispatcherLitematica dispatcher) {
        this.dispatcher = dispatcher;
        int workers = MeshQueue.workerCount(Runtime.getRuntime().availableProcessors());
        queue = new MeshQueue<>(workers, this, error ->
                LOG.warn("Schematic mesh failed. Failed background columns retry on the render thread.", error));
    }

    public static FastMeshing forDispatcher(ChunkRenderDispatcherLitematica dispatcher) {
        if (active == null || active.dispatcher != dispatcher) {
            stop();
            active = new FastMeshing(dispatcher);
        }
        return active;
    }

    public static void stop() {
        FastMeshing previous = active;
        active = null;
        if (previous != null) {
            previous.queue.close();
            previous.reset();
        }
    }

    public static void clear(ChunkRenderDispatcherLitematica dispatcher) {
        if (active != null && active.dispatcher == dispatcher) active.reset();
    }

    private void reset() {
        synchronized (CHANGES) {
            queue.clear();
            resorts.clear();
            overlayModels.clear();
            for (var ticket : tickets.values()) ticket.retired = true;
            tickets.clear();
            tracked.clear();
            refresh = false;
        }
    }

    public static void edited(BlockPos pos) {
        FastMeshing session = active;
        if (session == null) return;
        // The two-block halo can cross a corner. Include previously drawn columns between jobs.
        synchronized (CHANGES) {
            for (int z = (pos.getZ() - 2) >> 4; z <= (pos.getZ() + 2) >> 4; z++) {
                for (int x = (pos.getX() - 2) >> 4; x <= (pos.getX() + 2) >> 4; x++) {
                    var renderer = session.tracked.get(ChunkPos.pack(x, z));
                    if (renderer != null) session.queue.requestEdit(renderer);
                }
            }
        }
    }

    public static void reload() {
        FastMeshing session = active;
        if (session == null) return;
        LinkedHashSet<ChunkRendererSchematicVbo> pending;
        // A replaced chunk may have released its CPU job and still be awaiting a render-thread retry.
        synchronized (CHANGES) {
            pending = new LinkedHashSet<>(session.queue.keys());
            pending.addAll(session.tickets.keySet());
            session.reset();
        }
        pending.forEach(session::retry);
    }

    // Placement daemons enqueue dirty marks before (and sometimes without) a call to setNeedsUpdate.
    public static void changed(int x, int z) {
        notifyColumns(x, z, false);
    }

    public static void replaced(int x, int z) {
        notifyColumns(x, z, true);
    }

    private static void notifyColumns(int x, int z, boolean replaced) {
        synchronized (CHANGES) {
            FastMeshing session = active;
            if (session != null) {
                session.refresh = true;
                session.tickets.forEach((renderer, ticket) -> {
                    if (!ticket.samples(x, z)) return;
                    if (replaced) {
                        ticket.retired = true;
                        session.queue.invalidate(renderer);
                    } else {
                        session.queue.changed(renderer);
                    }
                });
            }
        }
    }

    public static void dirty(ChunkRendererSchematicVbo renderer) {
        FastMeshing session = active;
        if (session != null) session.queue.changed(renderer);
    }

    public static void invalidate(ChunkRendererSchematicVbo renderer) {
        FastMeshing session = active;
        if (session == null) return;
        synchronized (CHANGES) {
            session.tracked.remove(renderer.getChunkPos().pack(), renderer);
            session.queue.invalidate(renderer);
            session.forget(renderer);
        }
        session.resorts.remove(renderer);
    }

    private void forget(ChunkRendererSchematicVbo renderer) {
        synchronized (CHANGES) {
            var ticket = tickets.remove(renderer);
            if (ticket != null) ticket.retired = true;
        }
    }

    public void request(ChunkRendererSchematicVbo renderer, boolean urgent) {
        if (!ColumnTicket.attached(renderer)) return;
        synchronized (CHANGES) {
            tracked.put(renderer.getChunkPos().pack(), renderer);
        }
        queue.request(renderer, urgent, renderer.getDistanceSq());
    }

    public boolean idle() {
        return queue.isIdle() && resorts.isEmpty();
    }

    public void resort(ChunkRendererSchematicVbo renderer) {
        if (Configs.Visuals.RENDER_ENABLE_TRANSLUCENT_RESORTING.getBooleanValue()
                && renderer.chunkRenderData.getMeshDataCache()
                        .hasTransparentSortingDataForBlockLayer(ChunkSectionLayer.TRANSLUCENT)) {
            resorts.add(renderer);
        }
    }

    public boolean pump(long deadline) {
        boolean changed;
        var outdated = new ArrayList<ChunkRendererSchematicVbo>();
        synchronized (CHANGES) {
            changed = refresh;
            refresh = false;
            tickets.forEach((renderer, ticket) -> {
                if (ticket.retired) outdated.add(renderer);
            });
        }
        for (var renderer : outdated) retry(renderer);
        changed |= !outdated.isEmpty();
        if (Minecraft.getInstance().level == null || Minecraft.getInstance().getCameraEntity() == null) return changed;
        return queue.pump(deadline, this::resortNext) || changed;
    }

    private boolean resortNext() {
        if (resorts.isEmpty()) return false;
        var renderer = resorts.removeFirst();
        if (ColumnTicket.attached(renderer) && Configs.Visuals.RENDER_ENABLE_TRANSLUCENT_RESORTING.getBooleanValue()) {
            try {
                ColumnUpload.resort(renderer, dispatcher.getCameraPos());
            } catch (RuntimeException error) {
                queue.report(error);
            }
        }
        return true;
    }

    @Override
    public MeshQueue.Build<ColumnMesh> prepare(ChunkRendererSchematicVbo renderer) {
        if (!ColumnTicket.attached(renderer)) return null;
        ColumnTicket ticket = new ColumnTicket(renderer);
        if (!ticket.available()) {
            if (renderer.getPartsCount() == 0) {
                var pos = renderer.getChunkPos();
                renderer.clear();
                var gpu = renderer.worldRenderer.getChunkRendererGpuDispatcher();
                if (gpu != null) gpu.removeUploader(pos.x(), pos.z());
            }
            return null;
        }
        synchronized (CHANGES) {
            tickets.put(renderer, ticket);
        }
        if (ticket.level.isDebug()) {
            throw new UnsupportedOperationException("The debug world generates states outside chunk palettes");
        }
        ColumnInput input = ticket.snapshot(dispatcher.getCameraPos(), overlayModels);
        return cancelled -> ColumnMesh.build(input, cancelled);
    }

    @Override
    public ColumnMesh fallback(ChunkRendererSchematicVbo renderer) {
        var ticket = tickets.get(renderer);
        if (ticket == null) return null;
        if (!ticket.valid()) {
            retry(renderer);
            return null;
        }
        return ColumnMesh.retry(renderer, dispatcher.getCameraPos());
    }

    @Override
    public void publish(ChunkRendererSchematicVbo renderer, ColumnMesh mesh) {
        var ticket = tickets.get(renderer);
        if (ticket == null) return;
        if (!ticket.upload(mesh)) {
            retry(renderer);
            return;
        }
        forget(renderer);
        resorts.remove(renderer);
        if (ticket.moved(dispatcher.getCameraPos())) resort(renderer);
    }

    @Override
    public void failed(ChunkRendererSchematicVbo renderer) {
        // Only a change since capture or a later edit can restart a failed column.
        forget(renderer);
        resorts.remove(renderer);
    }

    private void retry(ChunkRendererSchematicVbo renderer) {
        forget(renderer);
        if (ColumnTicket.attached(renderer)) {
            renderer.setNeedsUpdate(false);
            renderer.worldRenderer.markNeedsUpdate();
        }
    }
}
