package swiftmatica.kept;

import com.google.common.collect.ImmutableList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.level.ChunkPos;

/** The kept models of one kind (containers or item frames), stored per chunk column. */
final class KeptColumns<T, M extends KeepableModels<T>> implements AutoCloseable {

    /** Columns nobody looked at for this long give their memory back. */
    private static final long UNUSED_NANOS = 60_000_000_000L;
    private static final long BAKE_NANOS_PER_FRAME = 3_000_000L;

    private static final class Column<T, M> {
        private final ColumnKey key;
        private final M models;
        private final List<KeptCell> cells;
        private final ImmutableList<T> others;
        private long lastUsed;

        private Column(ColumnKey key, M models, List<KeptCell> cells, ImmutableList<T> others) {
            this.key = key;
            this.models = models;
            this.cells = cells;
            this.others = others;
        }

        private void close() {
            cells.forEach(KeptCell::close);
        }
    }

    private final Supplier<M> factory;
    private final BakeBudget budget = new BakeBudget(BAKE_NANOS_PER_FRAME);
    private final Map<Long, Column<T, M>> columns = new HashMap<>();
    private final List<KeptCell> onScreen = new ArrayList<>();
    /** The column that is being made. Its turn ends when it is done, or when nobody looks at it any more. */
    private ColumnBake<T, M> bake;
    private long bakeChunk;
    private boolean bakeWanted;
    private M selected;

    KeptColumns(Supplier<M> factory) {
        this.factory = factory;
    }

    /** Starts a new frame. */
    void begin(long now) {
        deselect();
        budget.nextFrame();
        onScreen.clear();
        if (!bakeWanted) {
            stopBake();
        }
        bakeWanted = false;
        columns.values().removeIf(column -> {
            boolean unused = now - column.lastUsed > UNUSED_NANOS;
            if (unused) {
                column.close();
            }
            return unused;
        });
    }

    /**
     * Marks the column's kept cells for drawing and returns the objects that still have to be drawn the normal way. The game
     * hides containers more than 64 blocks away to save time; kept ones are cheap, so they show as far as the blocks do.
     */
    ImmutableList<T> select(ChunkPos chunk, ColumnKey key, ImmutableList<T> all, Predicate<T> inLayers, Frustum frustum,
            ModelCapture capture, long now) {
        deselect();
        Column<T, M> column = columns.get(chunk.pack());
        if (column == null || !column.key.equals(key)) {
            Column<T, M> made = make(chunk, key, all, inLayers, capture);
            if (made == null) {
                return all;
            }
            if (column != null) {
                column.close();
            }
            columns.put(chunk.pack(), made);
            column = made;
        }
        column.lastUsed = now;
        for (KeptCell cell : column.cells) {
            if (frustum.isVisible(cell.bounds())) {
                cell.markSpritesActive();
                onScreen.add(cell);
            }
        }
        selected = column.models;
        return column.others;
    }

    /** Litematica consumes each returned list before asking for the next column. */
    M selected() {
        return selected;
    }

    void deselect() {
        selected = null;
    }

    List<KeptCell> onScreen() {
        return List.copyOf(onScreen);
    }

    @Override
    public void close() {
        deselect();
        stopBake();
        columns.values().forEach(Column::close);
        columns.clear();
        onScreen.clear();
    }

    /** @return the finished column, or null when it needs more time or another column has its turn */
    private Column<T, M> make(ChunkPos chunk, ColumnKey key, ImmutableList<T> all, Predicate<T> inLayers, ModelCapture capture) {
        if (bake != null && bakeChunk == chunk.pack() && !bake.key().equals(key)) {
            // The other columns go first, or one that changes all the time would never let them have their turn.
            stopBake();
            return null;
        }
        if (bake != null && bakeChunk != chunk.pack()) {
            return null;
        }
        bakeWanted = true;
        if (!budget.mayStart()) {
            return null;
        }
        if (bake == null) {
            bake = new ColumnBake<>(key, factory.get(), chunk, all, inLayers);
            bakeChunk = chunk.pack();
        }
        budget.start(System.nanoTime());
        try {
            if (!bake.work(capture, () -> budget.mayGoOn(System.nanoTime()))) {
                return null;
            }
            Column<T, M> made = new Column<>(key, bake.models(), bake.upload(), bake.others());
            stopBake();
            return made;
        } finally {
            budget.stop(System.nanoTime());
        }
    }

    private void stopBake() {
        if (bake != null) {
            bake.close();
            bake = null;
        }
    }
}
