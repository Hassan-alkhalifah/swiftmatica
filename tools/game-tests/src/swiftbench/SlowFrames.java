package swiftbench;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Looks at the render thread every millisecond after loading and tells what each slow frame was busy with. */
final class SlowFrames {
    static final boolean ON = Boolean.getBoolean("swiftbench.slowFrames");
    private static final long FOR_NS = 1_500_000_000L;
    private static final List<Look> LOOKS = new ArrayList<>();

    private record Look(long at, StackTraceElement[] stack) {
    }

    private SlowFrames() {
    }

    static void watch(Thread render) {
        Thread watcher = new Thread(() -> {
            long end = System.nanoTime() + FOR_NS;
            while (System.nanoTime() < end) {
                StackTraceElement[] stack = render.getStackTrace();
                synchronized (LOOKS) {
                    LOOKS.add(new Look(System.nanoTime(), stack));
                }
                try {
                    Thread.sleep(1);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }, "SwiftBench-SlowFrames");
        watcher.setPriority(Thread.MAX_PRIORITY);
        watcher.setDaemon(true);
        watcher.start();
    }

    /** @param frames the end and the length of each frame */
    static void report(List<long[]> frames, long loadAt) {
        List<long[]> slow = frames.stream().filter(f -> f[0] > loadAt && f[0] < loadAt + FOR_NS)
                .sorted(Comparator.comparingLong(f -> -f[1])).limit(12).sorted(Comparator.comparingLong(f -> f[0])).toList();
        synchronized (LOOKS) {
            for (long[] frame : slow) {
                List<Look> during = LOOKS.stream().filter(look -> look.at() <= frame[0] && look.at() > frame[0] - frame[1]).toList();
                Map<String, Integer> busy = new LinkedHashMap<>();
                for (Look look : during) {
                    java.util.Arrays.stream(look.stack()).map(e -> e.getClassName().replaceAll(".*[.]", "") + "." + e.getMethodName())
                            .distinct().forEach(name -> busy.merge(name, 1, Integer::sum));
                }
                SwiftBench.LOG.info("SWIFTBENCH slow {}ms at {} looks={} {}", frame[1] / 1_000_000, (frame[0] - loadAt) / 1_000_000, during.size(),
                        busy.entrySet().stream().filter(e -> e.getValue() * 8 >= during.size() && e.getValue() * 100 < during.size() * 97)
                                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(45)
                                .map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(" ")));
            }
        }
    }
}
