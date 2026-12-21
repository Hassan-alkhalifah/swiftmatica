package swiftmatica.mesh;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class OverlayModelsTest {
    private final OverlayModels<Object, String> cache = new OverlayModels<>();
    private final Object state = new Object();
    private final List<String> lookups = new ArrayList<>();

    private String select(String primary, String second, String last) {
        return cache.select(state, primary, model -> !model.isEmpty(), key -> {
            assertSame(state, key);
            lookups.add("fallback");
            return second;
        }, key -> {
            assertSame(state, key);
            lookups.add("default");
            return last;
        });
    }

    @Test
    void ordinaryAndNullModelsDoNotEnterTheFallbackChain() {
        assertEquals("original", select("original", "other", "default"));
        assertNull(select(null, "other", "default"));
        assertTrue(lookups.isEmpty());
    }

    @Test
    void emptyPartsUseTheSecondModelUntilReload() {
        assertEquals("second", select("", "second", "default"));
        assertEquals("second", select("", "second", "default"));
        assertEquals(List.of("fallback"), lookups);
        cache.clear();
        assertEquals("new", select("", "new", "default"));
        assertEquals(List.of("fallback", "fallback"), lookups);
    }

    @Test
    void missingOrEmptyFallbackUsesDefaultAndCachesEvenAMiss() {
        assertEquals("default", select("", null, "default"));
        cache.clear();
        assertNull(select("", "", null));
        assertNull(select("", "", null));
        assertEquals(List.of("fallback", "default", "fallback", "default"), lookups);
    }
}
