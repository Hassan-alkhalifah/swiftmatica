// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package swiftmatica.mesh;

import java.util.Arrays;
import java.util.BitSet;

/** Collect one column, then finish once. Coordinates are relative to the column origin.
 * A batch is an uninterrupted sequence of one color and width in the original draw order. */
public final class OutlineMerger {
    @FunctionalInterface
    public interface Sink {
        void line(float x, float y, float z, float u, float v, float w,
                int color, float width, float nx, float ny, float nz);
    }

    private static final int LEVEL = 17 * 17 * 3;
    private static final int[] STEP = {3, LEVEL, 17 * 3};
    // A nearly horizontal projection can flip the shader's offset sign. Limit the span of one quad.
    private static final int MAX_RUN = 16;
    private final Sink output;
    private final OutlineEdges edges;
    private final boolean join;
    private final BitSet irregular = new BitSet();
    private int[][] grid = new int[16][];
    private float gridWidth;
    private int[] colors = new int[16];
    private int batch;
    private float lastWidth;

    public OutlineMerger(boolean keepAll, Sink output) {
        this(keepAll, true, output);
    }

    public OutlineMerger(boolean keepAll, boolean join, Sink output) {
        this.output = output;
        this.join = join;
        // Reduced outlines interleave opaque models with alpha-blended edges. Keep that whole stream intact.
        edges = keepAll ? null : new OutlineEdges();
    }

    public void box(int x, int y, int z, int color, float width) {
        int u = x + 1, v = y + 1, w = z + 1;
        edge(x, y, z, x, y, w, color, width);
        edge(x, y, w, x, v, w, color, width);
        edge(x, v, w, x, v, z, color, width);
        edge(x, v, z, x, y, z, color, width);
        edge(u, y, w, u, y, z, color, width);
        edge(u, y, z, u, v, z, color, width);
        edge(u, v, z, u, v, w, color, width);
        edge(u, v, w, u, y, w, color, width);
        edge(u, y, z, x, y, z, color, width);
        edge(x, v, z, u, v, z, color, width);
        edge(x, y, w, u, y, w, color, width);
        edge(u, v, w, x, v, w, color, width);
    }

    public void edge(float x, float y, float z, float u, float v, float w, int color, float width) {
        modelEdge(0, 0, 0, x, y, z, u, v, w, color, width);
    }

    public void modelEdge(float ox, float oy, float oz, float x, float y, float z,
            float u, float v, float w, int color, float width) {
        // Litematica normalizes in model space. Adding the height first can change the normal bytes.
        float dx = u - x, dy = v - y, dz = w - z;
        float squared = dx * dx + dy * dy + dz * dz;
        if (squared < 1.0e-8f) return;
        x += ox;
        y += oy;
        z += oz;
        u += ox;
        v += oy;
        w += oz;
        if (edges == null) {
            float inverse = 1f / (float) Math.sqrt(squared);
            output.line(x, y, z, u, v, w, color, width, dx * inverse, dy * inverse, dz * inverse);
            return;
        }
        if (batch == 0 || colors[batch] != color || width != lastWidth) startBatch(color, width);
        int axis = axis(x, y, z, u, v, w);
        boolean reverse = x > u || (x == u && (y > v || (y == v && z > w)));
        if (axis != 3) {
            boolean unit = switch (axis) {
                case 0 -> Math.abs(dx) == 1 && dy == 0 && dz == 0 && Math.abs(u - x) == 1;
                case 1 -> Math.abs(dy) == 1 && dx == 0 && dz == 0 && Math.abs(v - y) == 1;
                default -> Math.abs(dz) == 1 && dx == 0 && dy == 0 && Math.abs(w - z) == 1;
            };
            if (gridEdge(axis, reverse ? u : x, reverse ? v : y, reverse ? w : z,
                    reverse ? -batch : batch, unit && width == gridWidth)) return;
        }
        float inverse = 1f / (float) Math.sqrt(squared);
        int id = reverse ? edges.lookup(u, v, w, x, y, z, width) : edges.lookup(x, y, z, u, v, w, width);
        edges.visit(id, reverse ? -axis - 1 : axis + 1, batch, dx * inverse, dy * inverse, dz * inverse);
    }

    private void startBatch(int color, float width) {
        if (batch == 0) gridWidth = width;
        if (++batch == colors.length) colors = Arrays.copyOf(colors, batch * 2);
        colors[batch] = color;
        lastWidth = width;
    }

    private static int axis(float x, float y, float z, float u, float v, float w) {
        if (x != u) return y == v && z == w ? 0 : 3;
        if (y != v) return z == w ? 1 : 3;
        return z != w ? 2 : 3;
    }

    // A grid slot holds the last batch to visit the edge. Its sign retains the direction.
    private boolean gridEdge(int axis, float x, float y, float z, int signed, boolean unit) {
        if (!unit || !cell(x, y, z)) {
            int row = row(axis, x, y, z);
            if (row >= 0 && !irregular.get(row)) moveRow(axis, row);
            return false;
        }
        if (!irregular.isEmpty() && irregular.get(row(axis, x, y, z))) return false;
        int level = (int) y;
        if (level >= grid.length) grid = Arrays.copyOf(grid, Integer.highestOneBit(level) * 2);
        if (grid[level] == null) grid[level] = new int[LEVEL];
        grid[level][index(axis, (int) x, 0, (int) z)] = signed;
        return true;
    }

    private static boolean cell(float x, float y, float z) {
        return x >= 0 && x <= 16 && z >= 0 && z <= 16 && y >= 0 && y <= 4095
                && x == (int) x && y == (int) y && z == (int) z;
    }

    private static int index(int axis, int x, int y, int z) {
        return y * LEVEL + (z * 17 + x) * 3 + axis;
    }

    private static int row(int axis, float x, float y, float z) {
        if (axis == 0) x = 0;
        if (axis == 1) y = 0;
        if (axis == 2) z = 0;
        return cell(x, y, z) ? index(axis, (int) x, (int) y, (int) z) : -1;
    }

    // Sort a mixed row together so that a long model edge can block an identical grid join.
    private void moveRow(int axis, int row) {
        irregular.set(row);
        int limit = axis == 1 ? grid.length : 17;
        for (int i = 0; i < limit; i++) {
            int address = row + STEP[axis] * i;
            int y = address / LEVEL;
            if (y >= grid.length || grid[y] == null) continue;
            int slot = address % LEVEL;
            int signed = grid[y][slot];
            if (signed != 0) {
                grid[y][slot] = 0;
                storeGrid(axis, slot / 3 % 17, y, slot / 3 / 17, 1, signed, true);
            }
        }
    }

    public void finish() {
        if (edges == null || batch == 0) return;
        if (join) edges.join(MAX_RUN);
        for (int y = 0; y < grid.length; y++) {
            if (grid[y] == null) continue;
            for (int slot = 0; slot < LEVEL; slot++) {
                int signed = grid[y][slot];
                if (signed == 0) continue;
                int axis = slot % 3, x = slot / 3 % 17, z = slot / 3 / 17;
                int length = join ? joinGrid(axis, x, y, z, signed) : 1;
                storeGrid(axis, x, y, z, length, signed, false);
            }
        }
        edges.emit(output, colors, batch);
    }

    private int joinGrid(int axis, int x, int y, int z, int signed) {
        int address = index(axis, x, y, z);
        int limit = switch (axis) {
            case 0 -> Math.min(MAX_RUN, 17 - x);
            case 1 -> Math.min(MAX_RUN, grid.length - y);
            default -> Math.min(MAX_RUN, 17 - z);
        };
        int length = 1;
        while (length < limit) {
            address += STEP[axis];
            int[] level = grid[address / LEVEL];
            int slot = address % LEVEL;
            if (level == null || Math.abs(level[slot]) != Math.abs(signed)) break;
            level[slot] = 0;
            length++;
        }
        return length;
    }

    private void storeGrid(int axis, int x, int y, int z, int length, int signed, boolean move) {
        int sign = Integer.signum(signed);
        int nx = axis == 0 ? sign : 0, ny = axis == 1 ? sign : 0, nz = axis == 2 ? sign : 0;
        int u = x + length * Math.abs(nx), v = y + length * Math.abs(ny), w = z + length * Math.abs(nz);
        if (!move && batch == 1) {
            if (signed > 0) output.line(x, y, z, u, v, w, colors[1], gridWidth, nx, ny, nz);
            else output.line(u, v, w, x, y, z, colors[1], gridWidth, nx, ny, nz);
            return;
        }
        int id = move ? edges.lookup(x, y, z, u, v, w, gridWidth) : edges.create(x, y, z, u, v, w, gridWidth);
        edges.visit(id, sign * (axis + 1), Math.abs(signed), nx, ny, nz);
    }
}
