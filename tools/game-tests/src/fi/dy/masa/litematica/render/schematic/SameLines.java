// SPDX-License-Identifier: LGPL-3.0-only
// Test code that runs inside Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Whether two buffers of outlines look the same although one has fewer lines. Outlines are opaque and never hide each other
 * by depth, so of all lines over one place the last one gives the colour. Lines along an axis are cut at every end point that
 * either buffer has, and each piece must have the same last colour; all other lines must have an exact partner.
 */
final class SameLines {
    private static final int VERTEX = 24, LINE = 4 * VERTEX;

    private record Row(int axis, float a, float b, float width) {}
    private record Free(List<Float> ends, float width) {}
    private record Piece(float from, float to, int color, int order) {}
    private record Lines(Map<Row, List<Piece>> rows, Map<Free, Integer> free, int badDirections) {}

    /** @return null when they look the same, otherwise the first difference */
    static String difference(ByteBuffer original, ByteBuffer merged) {
        Lines old = read(original), now = read(merged);
        if (now.badDirections > 0) return now.badDirections + " lines whose direction does not follow the line";
        if (!old.free.equals(now.free)) return "lines that follow no axis: " + old.free.size() + " vs " + now.free.size() + " or other colours";
        if (!old.rows.keySet().equals(now.rows.keySet())) return "rows: " + old.rows.size() + " vs " + now.rows.size();
        for (Row row : old.rows.keySet()) {
            List<Piece> a = old.rows.get(row), b = now.rows.get(row);
            TreeSet<Float> cuts = new TreeSet<>();
            for (Piece p : a) { cuts.add(p.from); cuts.add(p.to); }
            for (Piece p : b) { cuts.add(p.from); cuts.add(p.to); }
            Float from = null;
            for (Float to : cuts) {
                if (from != null) {
                    Integer x = lastColor(a, from, to), y = lastColor(b, from, to);
                    if (x == null ? y != null : !x.equals(y)) return row + " from " + from + " to " + to + ": " + hex(x) + " vs " + hex(y);
                }
                from = to;
            }
        }
        return null;
    }

    private static String hex(Integer color) { return color == null ? "nothing" : Integer.toHexString(color); }

    private static Integer lastColor(List<Piece> pieces, float from, float to) {
        for (int i = pieces.size() - 1; i >= 0; i--) {
            if (pieces.get(i).from <= from && pieces.get(i).to >= to) return pieces.get(i).color;
        }
        return null;
    }

    private static Lines read(ByteBuffer source) {
        ByteBuffer in = source.duplicate().order(ByteOrder.nativeOrder());
        Lines lines = new Lines(new HashMap<>(), new HashMap<>(), 0);
        int bad = 0;
        for (int at = in.position(), order = 0; at < in.limit(); at += LINE, order++) {
            float[] p = new float[3], q = new float[3];
            for (int i = 0; i < 3; i++) {
                p[i] = in.getFloat(at + 4 * i) + 0f;
                q[i] = in.getFloat(at + 2 * VERTEX + 4 * i) + 0f;
                // A line is two corners at one end and two at the other.
                if (p[i] != in.getFloat(at + VERTEX + 4 * i) + 0f || q[i] != in.getFloat(at + 3 * VERTEX + 4 * i) + 0f) throw new IllegalStateException("not a line");
            }
            int color = in.getInt(at + 12);
            float width = in.getFloat(at + 20);
            float length = 0;
            for (int i = 0; i < 3; i++) length += (q[i] - p[i]) * (q[i] - p[i]);
            for (int i = 0; i < 3; i++) if (Math.abs(in.get(at + 16 + i) / 127f - (q[i] - p[i]) / Math.sqrt(length)) > 0.02) { bad++; break; }
            int axis = p[1] == q[1] && p[2] == q[2] ? 0 : p[0] == q[0] && p[2] == q[2] ? 1 : p[0] == q[0] && p[1] == q[1] ? 2 : -1;
            if (axis < 0) {
                List<Float> a = List.of(p[0], p[1], p[2]), b = List.of(q[0], q[1], q[2]);
                boolean swap = p[0] > q[0] || p[0] == q[0] && (p[1] > q[1] || p[1] == q[1] && p[2] > q[2]);
                List<Float> ends = new ArrayList<>(swap ? b : a);
                ends.addAll(swap ? a : b);
                lines.free.put(new Free(ends, width), color);
            } else {
                lines.rows.computeIfAbsent(new Row(axis, p[(axis + 1) % 3], p[(axis + 2) % 3], width), r -> new ArrayList<>())
                        .add(new Piece(Math.min(p[axis], q[axis]), Math.max(p[axis], q[axis]), color, order));
            }
        }
        return new Lines(lines.rows, lines.free, bad);
    }
}
