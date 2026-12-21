package swiftmatica.kept;

import com.google.common.collect.ImmutableList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/** The kept models of one kind (containers or item frames), stored per chunk column. */
final class KeptColumns<T> implements AutoCloseable {

    /** Cells are one chunk wide and this many blocks high: small enough to skip off-screen ones, big enough for few draws. */
    private static final int CELL_HEIGHT_BITS = 6;
    /** Columns nobody looked at for this long give their memory back. */
    private static final long UNUSED_NANOS = 60_000_000_000L;

    private static final class Column<T> {
        private final ColumnKey key;
        private final List<KeptCell> cells;
        private final ImmutableList<T> others;
        private long lastUsed;

        private Column(ColumnKey key, List<KeptCell> cells, ImmutableList<T> others) {
            this.key = key;
            this.cells = cells;
            this.others = others;
        }

        private void close() {
            cells.forEach(KeptCell::close);
        }
    }

    private static final long BAKE_NANOS_PER_FRAME = 3_000_000L;

    private final KeepableModels<T> models;
    private final BakeBudget budget = new BakeBudget(BAKE_NANOS_PER_FRAME);
    private final Map<Long, Column<T>> columns = new HashMap<>();
    private final List<KeptCell> onScreen = new ArrayList<>();

    KeptColumns(KeepableModels<T> models) {
        this.models = models;
    }

    /** Starts a new frame. */
    void begin(long now) {
        budget.nextFrame();
        onScreen.clear();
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
        Column<T> column = columns.get(chunk.pack());
        if (column == null || !column.key.equals(key)) {
            if (!budget.mayStart()) {
                return all;
            }
            long start = System.nanoTime();
            Column<T> baked = bake(chunk, key, all, inLayers, capture);
            budget.spent(System.nanoTime() - start);
            if (column != null) {
                column.close();
            }
            columns.put(chunk.pack(), baked);
            column = baked;
        }
        column.lastUsed = now;
        for (KeptCell cell : column.cells) {
            if (frustum.isVisible(cell.bounds())) {
                onScreen.add(cell);
            }
        }
        return column.others;
    }

    List<KeptCell> onScreen() {
        return List.copyOf(onScreen);
    }

    @Override
    public void close() {
        columns.values().forEach(Column::close);
        columns.clear();
        onScreen.clear();
    }

    private Column<T> bake(ChunkPos chunk, ColumnKey key, ImmutableList<T> all, Predicate<T> inLayers, ModelCapture capture) {
        Map<Integer, CellBuilder> builders = new TreeMap<>();
        ImmutableList.Builder<T> others = ImmutableList.builder();
        List<KeptCell> cells = new ArrayList<>();
        try {
            for (T object : all) {
                if (inLayers.test(object) && !(models.canKeep(object) && add(object, chunk, builders, capture))) {
                    others.add(object);
                }
            }
            for (CellBuilder builder : builders.values()) {
                if (!builder.isEmpty()) {
                    cells.add(builder.upload());
                }
            }
            return new Column<>(key, List.copyOf(cells), others.build());
        } catch (RuntimeException e) {
            cells.forEach(KeptCell::close);
            throw e;
        } finally {
            builders.values().forEach(CellBuilder::close);
        }
    }

    private boolean add(T object, ChunkPos chunk, Map<Integer, CellBuilder> builders, ModelCapture capture) {
        int level = models.position(object).getY() >> CELL_HEIGHT_BITS;
        CellBuilder builder = builders.computeIfAbsent(level, y -> new CellBuilder(
                new BlockPos(chunk.getMinBlockX(), y << CELL_HEIGHT_BITS, chunk.getMinBlockZ())));
        boolean kept = capture.capture((pose, out) -> models.draw(object, builder.origin(), pose, out), builder);
        if (kept) {
            builder.include(models.bounds(object));
        }
        return kept;
    }
}
