package swiftmatica;

/**
 * The background thread that upgrades schematics. Litematica reads them on the game's main thread and inside a world;
 * the mixins use {@link #isCurrent()} to give this thread what it would otherwise miss, and leave all other threads alone.
 */
public final class UpgraderThread extends Thread {

    UpgraderThread(Runnable work) {
        super(work, "Swiftmatica-Upgrader");
        setDaemon(true);
        setPriority(MIN_PRIORITY);
    }

    public static boolean isCurrent() {
        return currentThread() instanceof UpgraderThread;
    }
}
