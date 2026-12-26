package swiftmatica.kept;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChunkContentsTest {

    private final ChunkContents<String> contents = new ChunkContents<>();
    private final List<String> entities = new ArrayList<>(List.of("frame"));
    private int searches;

    private List<String> look(long chunk) {
        return contents.get(chunk, () -> {
            searches++;
            return entities;
        });
    }

    @Test
    void searchesOncePerChunk() {
        look(1);
        look(1);
        assertEquals(1, searches);
        look(2);
        assertEquals(2, searches);
    }

    @Test
    void searchesAgainAfterAChange() {
        look(1);
        contents.changed();
        entities.add("painting");
        contents.changed();
        assertEquals(List.of("frame", "painting"), look(1));
        assertEquals(2, searches);
    }

    @Test
    void forgetsWhatWasFoundInTheMiddleOfAChange() {
        contents.changed();
        assertEquals(List.of("frame"), look(1));
        entities.add("painting");
        contents.changed();
        assertEquals(List.of("frame", "painting"), look(1));
    }

    @Test
    void doesNotKeepAResultThatWasOvertakenByAChange() {
        contents.get(1, () -> {
            List<String> before = List.copyOf(entities);
            entities.add("painting");
            contents.changed();
            return before;
        });
        assertEquals(List.of("frame", "painting"), look(1));
    }
}
