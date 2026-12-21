package swiftmatica.kept;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ContentFingerprintTest {

    private final Object frame = new Object();
    private final Object otherFrame = new Object();
    private final Object item = new Object();
    private final Object otherItem = new Object();

    private long fingerprint(Object... parts) {
        ContentFingerprint result = new ContentFingerprint();
        for (Object part : parts) {
            if (part instanceof Integer number) {
                result.add(number);
            } else {
                result.add(part);
            }
        }
        return result.value();
    }

    @Test
    @DisplayName("the same objects in the same state give the same fingerprint")
    void value_unchanged_isStable() {
        assertEquals(fingerprint(frame, item, 3), fingerprint(frame, item, 3));
    }

    @Test
    @DisplayName("another item, rotation, object, order or count gives another fingerprint")
    void value_anyChange_differs() {
        long base = fingerprint(frame, item, 3);
        assertNotEquals(base, fingerprint(frame, otherItem, 3));
        assertNotEquals(base, fingerprint(frame, item, 4));
        assertNotEquals(base, fingerprint(otherFrame, item, 3));
        assertNotEquals(base, fingerprint(item, frame, 3));
        assertNotEquals(base, fingerprint(frame, item));
        assertNotEquals(fingerprint(), fingerprint(0));
    }

    @Test
    @DisplayName("equal but separate objects count as different, because only the object itself is kept")
    void value_usesIdentity() {
        assertNotEquals(fingerprint(new String("a")), fingerprint(new String("a")));
    }
}
