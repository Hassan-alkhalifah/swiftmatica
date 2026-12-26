package swiftbench;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import swiftmatica.FastLoadConfig;

/** Flips optimizeDrawing every frame and compares what the two neighbouring frames draw, over 16 camera directions. */
final class AbCheck {
    static final boolean ON = Boolean.getBoolean("swiftbench.ab");
    private static final int VIEWS = 16;
    private static final float[] PITCHES = {0f, 35f, -30f, 75f};
    private static boolean optimized;
    private static long lastFlip, viewSince;
    private static int view = -1;
    private static final Object[][] seen = new Object[2][2];
    private static final List<Long>[] times = new List[] {new ArrayList<Long>(), new ArrayList<Long>()};
    private static long compared, missing, extra, objects;
    private static final Set<String> examples = new HashSet<>();

    static void frame(Minecraft mc, double sec, float startYaw) {
        long now = System.nanoTime();
        int v = Math.min(VIEWS - 1, (int) ((sec - 12) * 2));
        if (v != view) {
            view = v;
            viewSince = now;
            seen[0] = new Object[2];
            seen[1] = new Object[2];
        }
        mc.player.setYRot(startYaw + 162f + v * 45f);
        mc.player.setXRot(PITCHES[v / 4]);
        boolean settled = now - viewSince > 200_000_000L;
        if (settled) {
            times[optimized ? 1 : 0].add(now - lastFlip);
            compare();
        }
        optimized = !optimized;
        lastFlip = now;
        try {
            Field f = Class.forName("swiftmatica.Swiftmatica").getDeclaredField("config");
            f.setAccessible(true);
            f.set(null, new FastLoadConfig(true, true, 5, 4, optimized, false, false, false));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static void drew(int kind, Collection<?> states) {
        if (view < 0 || System.nanoTime() - viewSince < 150_000_000L) return;
        Set<String> s = new HashSet<>();
        for (Object o : states) {
            if (o instanceof BlockEntityRenderState b) s.add(b.getClass().getSimpleName() + "@" + b.blockPos.toShortString());
            else if (o instanceof EntityRenderState e) s.add(e.entityType + "@" + e.x + "," + e.y + "," + e.z);
        }
        seen[optimized ? 1 : 0][kind] = s;
    }

    private static void compare() {
        for (int kind = 0; kind < 2; kind++) {
            Set<String> off = (Set<String>) seen[0][kind], on = (Set<String>) seen[1][kind];
            if (off == null || on == null) continue;
            compared++;
            objects += off.size();
            for (String o : off) if (!on.contains(o)) { missing++; if (examples.size() < 6) examples.add("missing " + o); }
            for (String o : on) if (!off.contains(o)) { extra++; if (examples.size() < 6) examples.add("extra " + o); }
        }
    }

    static String result() {
        return "compared=" + compared + " objects=" + objects + " missing=" + missing + " extra=" + extra + " " + examples
                + " | frame p50 off=" + p(0, .5) + "ms on=" + p(1, .5) + "ms, p99 off=" + p(0, .99) + "ms on=" + p(1, .99) + "ms, frames " + times[0].size() + "/" + times[1].size();
    }

    private static String p(int i, double q) {
        long[] a = times[i].stream().mapToLong(Long::longValue).toArray();
        Arrays.sort(a);
        return a.length == 0 ? "?" : String.format("%.1f", a[(int) (q * (a.length - 1))] / 1e6);
    }
}
