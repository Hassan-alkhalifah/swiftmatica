package swiftmatica.kept;

/** Limits how long one frame may spend on turning models into kept meshes. */
final class BakeBudget {

    private final long limitNanos;
    private long spentNanos;

    BakeBudget(long limitNanos) {
        this.limitNanos = limitNanos;
    }

    void nextFrame() {
        spentNanos = 0;
    }

    boolean mayStart() {
        return spentNanos < limitNanos;
    }

    void spent(long nanos) {
        spentNanos += nanos;
    }
}
