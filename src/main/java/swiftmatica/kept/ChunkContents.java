package swiftmatica.kept;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/** Remembers what was found in each chunk until anything changes. Safe to use from several threads. */
public final class ChunkContents<T> {

    private record Found<T>(long changes, List<T> contents) {
    }

    private final Map<Long, Found<T>> chunks = new ConcurrentHashMap<>();
    private final AtomicLong changes = new AtomicLong();

    /** Call this before and after every change, so that nothing found in the middle of one is remembered. */
    public void changed() {
        changes.incrementAndGet();
        if (!chunks.isEmpty()) {
            chunks.clear();
        }
    }

    public List<T> get(long chunk, Supplier<List<T>> search) {
        long now = changes.get();
        Found<T> known = chunks.get(chunk);
        if (known != null && known.changes() == now) {
            return known.contents();
        }
        List<T> contents = List.copyOf(search.get());
        chunks.put(chunk, new Found<>(now, contents));
        return contents;
    }
}
