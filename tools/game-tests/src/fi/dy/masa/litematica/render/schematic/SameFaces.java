// SPDX-License-Identifier: LGPL-3.0-only
// Test code that runs inside Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0.
package fi.dy.masa.litematica.render.schematic;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** Compare POSITION_COLOR quads without assuming anything about the mesher's grid or traversal. */
final class SameFaces {
    private static final int VERTEX = 16, QUAD = 4 * VERTEX;

    private record Plane(int axis, float coordinate, boolean positive) {}
    private record Rect(float left, float right, float bottom, float top, int run) {}
    private record Free(int run, ByteBuffer bytes) {}
    private record Faces(List<Integer> colors, Map<Plane, List<Rect>> planes, List<Free> other) {}

    /** Null means equal. Global run numbers also catch a colour crossing a quad on a different plane. */
    static String difference(ByteBuffer original, ByteBuffer merged) {
        Faces old = read(original), now = read(merged);
        if (!old.colors.equals(now.colors)) {
            int i = 0;
            while (i < Math.min(old.colors.size(), now.colors.size()) && old.colors.get(i).equals(now.colors.get(i))) i++;
            return "colour run " + i + ": " + color(old, i) + " vs " + color(now, i);
        }
        if (!old.other.equals(now.other)) return "non-rectangular quads differ in vertices, colour, count or order";
        if (!old.planes.keySet().equals(now.planes.keySet())) {
            for (Plane p : old.planes.keySet()) if (!now.planes.containsKey(p)) return "missing " + p;
            for (Plane p : now.planes.keySet()) if (!old.planes.containsKey(p)) return "extra " + p;
        }
        for (var entry : old.planes.entrySet()) {
            Plane plane = entry.getKey();
            List<Rect> a = entry.getValue(), b = now.planes.get(plane);
            if (a.equals(b)) continue;
            TreeSet<Float> horizontal = new TreeSet<>(), vertical = new TreeSet<>();
            for (List<Rect> faces : List.of(a, b)) {
                for (Rect r : faces) {
                    horizontal.add(r.left);
                    horizontal.add(r.right);
                    vertical.add(r.bottom);
                    vertical.add(r.top);
                }
            }
            List<Float> cuts = new ArrayList<>(vertical);
            Float left = null;
            for (float right : horizontal) {
                if (left != null) {
                    var before = layers(a, left, right, cuts);
                    var after = layers(b, left, right, cuts);
                    for (int i = 0; i < cuts.size() - 1; i++) {
                        if (!before.get(i).equals(after.get(i))) {
                            return plane + " [" + left + ", " + right + "] x [" + cuts.get(i) + ", "
                                    + cuts.get(i + 1) + "] run numbers " + before.get(i) + " vs " + after.get(i);
                        }
                    }
                }
                left = right;
            }
        }
        return null;
    }

    private static String color(Faces faces, int i) {
        return i == faces.colors.size() ? "end" : Integer.toHexString(faces.colors.get(i));
    }

    // Keep one strip at a time. Repeating a run number records each layer, including identical quads.
    private static List<List<Integer>> layers(List<Rect> faces, float left, float right, List<Float> cuts) {
        List<List<Integer>> strip = new ArrayList<>(cuts.size() - 1);
        for (int i = 1; i < cuts.size(); i++) strip.add(new ArrayList<>());
        for (Rect r : faces) {
            if (r.left > left || r.right < right) continue;
            int start = Collections.binarySearch(cuts, r.bottom);
            int end = Collections.binarySearch(cuts, r.top);
            for (int i = start; i < end; i++) strip.get(i).add(r.run);
        }
        return strip;
    }

    private static Faces read(ByteBuffer source) {
        ByteBuffer in = source.duplicate().order(ByteOrder.nativeOrder());
        if (in.remaining() % QUAD != 0) throw new IllegalArgumentException("incomplete POSITION_COLOR quad");
        Faces result = new Faces(new ArrayList<>(), new HashMap<>(), new ArrayList<>());
        float[][] p = new float[3][4];
        for (int at = in.position(); at < in.limit(); at += QUAD) {
            int color = in.getInt(at + 12);
            if (result.colors.isEmpty() || result.colors.getLast() != color) result.colors.add(color);
            int run = result.colors.size() - 1;
            for (int i = 0; i < 4; i++) {
                int vertex = at + i * VERTEX;
                if (in.getInt(vertex + 12) != color) throw new IllegalArgumentException("mixed colours at " + at);
                for (int axis = 0; axis < 3; axis++) p[axis][i] = in.getFloat(vertex + 4 * axis) + 0f;
            }
            if (!rectangle(result, run, p)) result.other.add(new Free(run, in.slice(at, QUAD)));
        }
        return result;
    }

    // Walk the four edges. They must follow two alternating axes and visit the four corners once.
    private static boolean rectangle(Faces result, int run, float[][] p) {
        int first = -1, second = -1;
        for (int i = 0; i < 4; i++) {
            int axis = -1;
            for (int d = 0; d < 3; d++) {
                if (!Float.isFinite(p[d][i])) return false;
                if (p[d][i] == p[d][(i + 1) % 4]) continue;
                if (axis >= 0) return false;
                axis = d;
            }
            if (axis < 0) return false;
            if (i == 0) first = axis;
            if (i == 1) second = axis;
            if (axis != (i % 2 == 0 ? first : second) || (i > 0 && first == second)) return false;
        }
        int normal = 3 - first - second;
        int u = normal == 0 ? 2 : 0, v = 3 - normal - u;
        boolean positive = (first + 1) % 3 == second;
        if (p[first][1] < p[first][0]) positive = !positive;
        if (p[second][2] < p[second][1]) positive = !positive;
        Plane plane = new Plane(normal, p[normal][0], positive);
        result.planes.computeIfAbsent(plane, key -> new ArrayList<>()).add(new Rect(
                Math.min(p[u][0], p[u][2]), Math.max(p[u][0], p[u][2]),
                Math.min(p[v][0], p[v][2]), Math.max(p[v][0], p[v][2]), run));
        return true;
    }
}
