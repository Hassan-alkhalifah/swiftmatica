package swiftmatica;

/**
 * A background thread that reads schematics. Litematica does that on the game's main thread and inside a world;
 * the mixins use {@link #isCurrent()} to give this thread what it would otherwise miss, and leave all other threads alone.
 */
public final class UpgraderThread extends Thread {
    private final boolean playerIsWaiting;

    UpgraderThread(Runnable work, String name, int priority, boolean playerIsWaiting) {
        super(work, name);
        this.playerIsWaiting = playerIsWaiting;
        setDaemon(true);
        setPriority(priority);
    }

    public static boolean isCurrent() {
        return currentThread() instanceof UpgraderThread;
    }

    /** Messages about a file that the player just clicked belong on the screen, the others in the log. */
    public static boolean isPlayerWaiting() {
        return currentThread() instanceof UpgraderThread thread && thread.playerIsWaiting;
    }
}
