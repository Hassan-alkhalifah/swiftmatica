package swiftmatica.mesh;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/** Render-thread fallback decisions, scoped to one renderer and resource generation. */
public final class OverlayModels<S, M> {
    private final Map<S, M> alternatives = new IdentityHashMap<>();

    public M select(S state, M primary, Predicate<M> hasParts, Function<S, M> fallback, Function<S, M> defaultModel) {
        // getModelParts only enters its fallback chain for a non-null model with an empty parts list.
        if (primary == null || hasParts.test(primary)) return primary;
        if (!alternatives.containsKey(state)) {
            M second = fallback.apply(state);
            M selected = second != null && hasParts.test(second) ? second : defaultModel.apply(state);
            // Cache even a null result. Looking up the fallback state can log a warning.
            alternatives.put(state, selected);
        }
        return alternatives.get(state);
    }

    public void clear() {
        alternatives.clear();
    }
}
