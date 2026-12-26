// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package swiftmatica.mesh;

import it.unimi.dsi.fastutil.ints.IntArrays;
import java.util.Arrays;

/** Exact geometry and width for edges outside the unit grid. Index zero means empty. */
final class OutlineEdges {
    // Two ordered endpoints, width and the original signed model normal.
    private static final int STRIDE = 10;
    private static final int INITIAL = 256;
    private float[] data = new float[INITIAL * STRIDE];
    private int[] run = new int[INITIAL];
    private byte[] direction = new byte[INITIAL];
    private int[] slots = new int[INITIAL];
    private int hashed;
    private int size;

    private int axis(int id) {
        return Math.abs(direction[id]) - 1;
    }

    private float start(int id, int axis) {
        return data[id * STRIDE + axis];
    }

    private float end(int id, int axis) {
        return data[id * STRIDE + 3 + axis];
    }

    private float width(int id) {
        return data[id * STRIDE + 6];
    }

    int create(float x, float y, float z, float u, float v, float w, float width) {
        int id = ++size;
        if (id == run.length) grow();
        int p = id * STRIDE;
        data[p] = x;
        data[p + 1] = y;
        data[p + 2] = z;
        data[p + 3] = u;
        data[p + 4] = v;
        data[p + 5] = w;
        data[p + 6] = width;
        return id;
    }

    private void grow() {
        int capacity = run.length * 2;
        data = Arrays.copyOf(data, capacity * STRIDE);
        run = Arrays.copyOf(run, capacity);
        direction = Arrays.copyOf(direction, capacity);
    }

    int lookup(float x, float y, float z, float u, float v, float w, float width) {
        int mask = slots.length - 1;
        int slot = hash(x, y, z, u, v, w, width) & mask;
        while (slots[slot] != 0) {
            int id = slots[slot];
            int p = id * STRIDE;
            if (data[p] == x && data[p + 1] == y && data[p + 2] == z
                    && data[p + 3] == u && data[p + 4] == v && data[p + 5] == w
                    && data[p + 6] == width) return id;
            slot = (slot + 1) & mask;
        }
        int id = create(x, y, z, u, v, w, width);
        slots[slot] = id;
        if (++hashed * 3 >= slots.length * 2) rehash();
        return id;
    }

    private void rehash() {
        int[] old = slots;
        slots = new int[old.length * 2];
        int mask = slots.length - 1;
        for (int id : old) {
            if (id == 0) continue;
            int p = id * STRIDE;
            int slot = hash(data[p], data[p + 1], data[p + 2], data[p + 3],
                    data[p + 4], data[p + 5], data[p + 6]) & mask;
            while (slots[slot] != 0) slot = (slot + 1) & mask;
            slots[slot] = id;
        }
    }

    private static int bits(float x) {
        return x == 0 ? 0 : Float.floatToRawIntBits(x);
    }

    private static int hash(float x, float y, float z, float u, float v, float w, float width) {
        int h = bits(x);
        h = Integer.rotateLeft(h, 7) ^ bits(y);
        h = Integer.rotateLeft(h, 7) ^ bits(z);
        h = Integer.rotateLeft(h, 7) ^ bits(u);
        h = Integer.rotateLeft(h, 7) ^ bits(v);
        h = Integer.rotateLeft(h, 7) ^ bits(w);
        return it.unimi.dsi.fastutil.HashCommon.murmurHash3(h ^ bits(width));
    }

    void visit(int id, int dir, int batch, float nx, float ny, float nz) {
        // Replacing the batch as well as the direction keeps the last writer, even for red, blue, red.
        direction[id] = (byte) dir;
        run[id] = batch;
        int p = id * STRIDE;
        data[p + 7] = nx;
        data[p + 8] = ny;
        data[p + 9] = nz;
    }

    private boolean canJoin(int id, int axis) {
        // Truncating a component just below 1 stores 126 instead of 127.
        int p = id * STRIDE + 7;
        return Math.abs(data[p + axis]) >= 1 && data[p + (axis + 1) % 3] == 0
                && data[p + (axis + 2) % 3] == 0;
    }

    void join(int limit) {
        if (size < 2) return;
        int[] ids = new int[size];
        int count = 0;
        for (int id = 1; id <= size; id++) {
            if (axis(id) < 3) ids[count++] = id;
        }
        if (count < 2) return;
        IntArrays.quickSort(ids, 0, count, this::compare);
        int first = ids[0];
        for (int i = 1; i < count; i++) {
            int other = ids[i];
            int axis = axis(first);
            if (run[first] == run[other] && axis(other) == axis && end(first, axis) == start(other, axis)
                    && end(other, axis) - start(first, axis) <= limit && sameRow(first, other, axis)
                    && canJoin(first, axis) && canJoin(other, axis)) {
                data[first * STRIDE + 3 + axis] = end(other, axis);
                run[other] = 0;
            } else {
                first = other;
            }
        }
    }

    private boolean sameRow(int a, int b, int axis) {
        for (int i = 0; i < 3; i++) {
            if (i != axis && start(a, i) != start(b, i)) return false;
        }
        return true;
    }

    private int compare(int a, int b) {
        int axis = axis(a);
        int cmp = axis - axis(b);
        if (cmp != 0) return cmp;
        cmp = Float.compare(width(a), width(b));
        if (cmp != 0) return cmp;
        for (int i = 0; i < 3; i++) {
            if (i == axis) continue;
            cmp = Float.compare(start(a, i), start(b, i));
            if (cmp != 0) return cmp;
        }
        cmp = Float.compare(start(a, axis), start(b, axis));
        return cmp != 0 ? cmp : Float.compare(end(a, axis), end(b, axis));
    }

    void emit(OutlineMerger.Sink sink, int[] colors, int runs) {
        if (size == 0) return;
        // Reuse run[] as a linked list per batch. This also orders partial overlaps and crossings.
        int[] head = new int[runs + 1];
        for (int id = size; id > 0; id--) {
            int batch = run[id];
            if (batch == 0) continue;
            run[id] = head[batch];
            head[batch] = id;
        }
        for (int batch = 1; batch <= runs; batch++) {
            for (int id = head[batch]; id != 0; id = run[id]) {
                int p = id * STRIDE;
                int a = direction[id] > 0 ? p : p + 3;
                int b = direction[id] > 0 ? p + 3 : p;
                sink.line(data[a], data[a + 1], data[a + 2], data[b], data[b + 1], data[b + 2],
                        colors[batch], data[p + 6], data[p + 7], data[p + 8], data[p + 9]);
            }
        }
    }
}
