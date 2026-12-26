package swiftmatica.kept;

import com.google.common.collect.ImmutableList;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/** Turns the objects of one column into kept cells, spread over as many frames as it takes. */
final class ColumnBake<T, M extends KeepableModels<T>> implements AutoCloseable {

    /** Cells are one chunk wide and this many blocks high: small enough to skip off-screen ones, big enough for few draws. */
    private static final int CELL_HEIGHT_BITS = 6;

    private final ColumnKey key;
    private final M models;
    private final ChunkPos chunk;
    private final Iterator<T> left;
    private final Predicate<T> inLayers;
    private final Map<Integer, CellBuilder> builders = new TreeMap<>();
    private final ImmutableList.Builder<T> others = ImmutableList.builder();

    ColumnBake(ColumnKey key, M models, ChunkPos chunk, ImmutableList<T> all, Predicate<T> inLayers) {
        this.key = key;
        this.models = models;
        this.chunk = chunk;
        this.left = all.iterator();
        this.inLayers = inLayers;
    }

    ColumnKey key() {
        return key;
    }

    M models() {
        return models;
    }

    /** Always does at least one object. @return true when all of them are done */
    boolean work(ModelCapture capture, BooleanSupplier mayGoOn) {
        while (left.hasNext()) {
            T object = left.next();
            if (inLayers.test(object) && !(models.canKeep(object) && add(object, capture))) {
                others.add(object);
            }
            if (!mayGoOn.getAsBoolean()) {
                break;
            }
        }
        return !left.hasNext();
    }

    /** The objects that still have to be drawn the normal way. */
    ImmutableList<T> others() {
        return others.build();
    }

    List<KeptCell> upload() {
        List<KeptCell> cells = new ArrayList<>();
        try {
            for (CellBuilder builder : builders.values()) {
                if (!builder.isEmpty()) {
                    cells.add(builder.upload());
                }
            }
            return List.copyOf(cells);
        } catch (RuntimeException e) {
            cells.forEach(KeptCell::close);
            throw e;
        }
    }

    @Override
    public void close() {
        builders.values().forEach(CellBuilder::close);
        builders.clear();
    }

    private boolean add(T object, ModelCapture capture) {
        int level = models.position(object).getY() >> CELL_HEIGHT_BITS;
        CellBuilder builder = builders.computeIfAbsent(level, y -> new CellBuilder(
                new BlockPos(chunk.getMinBlockX(), y << CELL_HEIGHT_BITS, chunk.getMinBlockZ())));
        boolean kept = models.capture(object, builder, capture);
        if (kept) {
            builder.include(models.bounds(object));
        }
        return kept;
    }
}
