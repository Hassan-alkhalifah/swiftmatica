package swiftmatica;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Files that a background thread is reading, so the upgrader and the load button never do the same slow work twice. */
final class BusyFiles {
    private static final Map<Path, Thread> OWNERS = new HashMap<>();

    private BusyFiles() {
    }

    static synchronized boolean tryClaim(Path file) {
        return OWNERS.putIfAbsent(key(file), Thread.currentThread()) == null;
    }

    /** Waits until the file is free. A player is waiting too, so whoever has it gets a normal share of the processor. */
    static synchronized void claim(Path file) throws InterruptedException {
        while (!tryClaim(file)) {
            OWNERS.get(key(file)).setPriority(Thread.NORM_PRIORITY);
            BusyFiles.class.wait();
        }
    }

    static synchronized void release(Path file) {
        OWNERS.remove(key(file), Thread.currentThread());
        BusyFiles.class.notifyAll();
    }

    private static Path key(Path file) {
        return file.toAbsolutePath().normalize();
    }
}
