package swiftmatica.kept;

/** Limits how long one frame may spend on turning models into kept meshes. */
final class BakeBudget {

    private final long limitNanos;
    private long spentNanos;
    private long startedAt;

    BakeBudget(long limitNanos) {
        this.limitNanos = limitNanos;
    }

    void nextFrame() {
        spentNanos = 0;
    }

    boolean mayStart() {
        return spentNanos < limitNanos;
    }

    void start(long now) {
        startedAt = now;
    }

    boolean mayGoOn(long now) {
        return spentNanos + now - startedAt < limitNanos;
    }

    void stop(long now) {
        spentNanos += now - startedAt;
    }
}
