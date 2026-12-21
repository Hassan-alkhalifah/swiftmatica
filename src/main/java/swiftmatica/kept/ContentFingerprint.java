package swiftmatica.kept;

/** A cheap number that changes when any of the added objects is replaced or any added number changes. */
final class ContentFingerprint {

    private static final long MULTIPLIER = 0x9E3779B97F4A7C15L;

    private long value = 1;

    void add(Object object) {
        add(System.identityHashCode(object));
    }

    void add(int number) {
        long mixed = (value ^ number) * MULTIPLIER;
        value = (mixed ^ mixed >>> 32) + 1;
    }

    long value() {
        return value;
    }
}
