package swiftmatica.mesh;

import java.util.Arrays;

/**
 * Joins whole block faces that lie side by side into bigger rectangles. The faces are see-through, so the number of layers over
 * every point must stay the same, and different colours must stay in their order. Within an uninterrupted sequence of one
 * colour the order makes no difference, so only faces of the same sequence are joined.
 *
 * <p>Coordinates are relative to the column's origin. Collect one column, then finish once.
 */
public final class FaceMerger {

    @FunctionalInterface
    public interface Sink {
        void corner(float x, float y, float z, int color);
    }

    /** Sections are 16 blocks high, and so are the biggest rectangles. */
    private static final int BITS = 4, SIZE = 1 << BITS, CELLS = SIZE * SIZE * SIZE, SECTION = 6 * CELLS;
    private static final int MAX_SECTIONS = 256;
    /** How far apart neighbours along x, y and z are in {@link #sections}. */
    private static final int[] STEP = {1, SIZE * SIZE, SIZE};

    private final Sink output;
    /** How often each face of each block is waiting, per section: first by direction, then by block. */
    private byte[][] sections = new byte[4][];
    /** Every waiting face, in the order of arrival. */
    private int[] waiting = new int[256];
    private int count;
    private int color;

    public FaceMerger(Sink output) {
        this.output = output;
    }

    /** @param p x, y and z of the four corners */
    public void face(float[] p, int argb) {
        if (argb != color) {
            finish();
            color = argb;
        }
        int address = address(p);
        if (address < 0 || !store(address)) {
            for (int i = 0; i < 12; i += 3) {
                output.corner(p[i], p[i + 1], p[i + 2], argb);
            }
        }
    }

    public void finish() {
        for (int i = 0; i < count; i++) {
            int address = waiting[i];
            byte[] cells = sections[address / SECTION];
            if (cells[address % SECTION] > 0) {
                join(cells, address);
            }
        }
        count = 0;
    }

    private boolean store(int address) {
        int section = address / SECTION;
        if (section >= sections.length) {
            sections = Arrays.copyOf(sections, Math.max(section + 1, sections.length * 2));
        }
        if (sections[section] == null) {
            sections[section] = new byte[SECTION];
        }
        if (sections[section][address % SECTION] == Byte.MAX_VALUE) {
            return false;
        }
        sections[section][address % SECTION]++;
        if (count == waiting.length) {
            waiting = Arrays.copyOf(waiting, count * 2);
        }
        waiting[count++] = address;
        return true;
    }

    /** @return where to count this face, or -1 when it is not exactly one side of a block */
    private static int address(float[] p) {
        int normal = p[0] == p[3] && p[0] == p[6] && p[0] == p[9] ? 0 : p[1] == p[4] && p[1] == p[7] && p[1] == p[10] ? 1 : 2;
        int u = (normal + 1) % 3, v = (normal + 2) % 3;
        if (p[normal] != p[normal + 6] || p[normal] != p[normal + 3] || p[normal] != p[normal + 9]) {
            return -1;
        }
        // Opposite corners of a parallelogram have the same middle; with one straight unit edge at each side it is a unit square.
        float au = p[3 + u] - p[u], av = p[3 + v] - p[v], bu = p[6 + u] - p[3 + u], bv = p[6 + v] - p[3 + v];
        boolean square = Math.abs(au) + Math.abs(av) == 1 && Math.abs(bu) + Math.abs(bv) == 1 && au * bu + av * bv == 0
                && au * av == 0 && bu * bv == 0
                && p[9 + u] == p[u] + bu && p[9 + v] == p[v] + bv;
        if (!square) {
            return -1;
        }
        boolean outwards = au * bv - av * bu > 0;
        float[] cell = new float[3];
        cell[normal] = outwards ? p[normal] - 1 : p[normal];
        cell[u] = Math.min(p[u], p[6 + u]);
        cell[v] = Math.min(p[v], p[6 + v]);
        int x = (int) cell[0], y = (int) cell[1], z = (int) cell[2];
        if (x != cell[0] || y != cell[1] || z != cell[2] || x < 0 || x >= SIZE || z < 0 || z >= SIZE || y < 0 || y >= MAX_SECTIONS * SIZE) {
            return -1;
        }
        int direction = normal * 2 + (outwards ? 1 : 0);
        return (y >> BITS) * SECTION + direction * CELLS + (y & SIZE - 1) * STEP[1] + z * STEP[2] + x;
    }

    /** Takes the biggest rectangle that starts at this face, one layer deep. */
    private void join(byte[] cells, int address) {
        int start = address % SECTION, direction = start / CELLS, normal = direction / 2;
        int u = (normal + 1) % 3, v = (normal + 2) % 3;
        int cell = start % CELLS;
        int[] at = {cell & SIZE - 1, cell >> 2 * BITS, cell >> BITS & SIZE - 1};
        int width = 1, height = 1;
        while (at[u] + width < SIZE && cells[start + width * STEP[u]] > 0) {
            width++;
        }
        while (at[v] + height < SIZE && isFull(cells, start + height * STEP[v], width, STEP[u])) {
            height++;
        }
        for (int j = 0; j < height; j++) {
            for (int i = 0; i < width; i++) {
                cells[start + j * STEP[v] + i * STEP[u]]--;
            }
        }
        at[1] += address / SECTION * SIZE;
        boolean outwards = (direction & 1) == 1;
        at[normal] += outwards ? 1 : 0;
        corner(at, u, 0, v, 0);
        corner(at, u, outwards ? width : 0, v, outwards ? 0 : height);
        corner(at, u, width, v, height);
        corner(at, u, outwards ? 0 : width, v, outwards ? height : 0);
    }

    private static boolean isFull(byte[] cells, int from, int width, int step) {
        for (int i = 0; i < width; i++) {
            if (cells[from + i * step] <= 0) {
                return false;
            }
        }
        return true;
    }

    private void corner(int[] at, int u, int alongU, int v, int alongV) {
        output.corner(at[0] + (u == 0 ? alongU : v == 0 ? alongV : 0), at[1] + (u == 1 ? alongU : v == 1 ? alongV : 0),
                at[2] + (u == 2 ? alongU : v == 2 ? alongV : 0), color);
    }
}
