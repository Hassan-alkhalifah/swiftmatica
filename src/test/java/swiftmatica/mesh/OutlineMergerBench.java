// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package swiftmatica.mesh;

import java.util.Arrays;
import java.util.Locale;

/** Standalone CPU timing. No game classes or vertex buffer. */
public final class OutlineMergerBench implements OutlineMerger.Sink {
    private static final int BLOCKS = 60000;
    private static final int COLOR = 0xffc0e0ff;
    private static final int[][] FACES = {
        {0, 1, 5, 4}, {2, 6, 7, 3}, {0, 2, 3, 1}, {4, 5, 7, 6}, {0, 4, 6, 2}, {1, 3, 7, 5}
    };
    private int lines;
    private float checksum;

    @Override
    public void line(float x, float y, float z, float u, float v, float w,
            int color, float width, float nx, float ny, float nz) {
        lines++;
        checksum += (u - x) * nx + (v - y) * ny + (w - z) * nz;
    }

    private void run() {
        lines = 0;
        checksum = 0;
        // Thirty independent columns of 16 x 25 x 5, in BlockPos.betweenClosed order.
        for (int col = 0; col < 30; col++) {
            var merger = new OutlineMerger(false, this);
            for (int z = 0; z < 5; z++) {
                for (int y = 0; y < 25; y++) {
                    for (int x = 0; x < 16; x++) cube(merger, x, y, z);
                }
            }
            merger.finish();
        }
    }

    private static void cube(OutlineMerger merger, int x, int y, int z) {
        for (int[] face : FACES) {
            for (int i = 0; i < 4; i++) {
                int a = face[i], b = face[(i + 1) & 3];
                merger.modelEdge(x, y, z, a & 1, a >> 1 & 1, a >> 2, b & 1, b >> 1 & 1, b >> 2, COLOR, 2);
            }
        }
    }

    public static void main(String[] args) {
        var bench = new OutlineMergerBench();
        for (int i = 0; i < 10; i++) bench.run();
        long[] nanos = new long[21];
        for (int i = 0; i < nanos.length; i++) {
            long start = System.nanoTime();
            bench.run();
            nanos[i] = System.nanoTime() - start;
            if (bench.checksum != 30 * (16 * 26 * 6 + 25 * 17 * 6 + 5 * 17 * 26)) throw new AssertionError();
        }
        Arrays.sort(nanos);
        double median = nanos[nanos.length / 2] / 1e6;
        System.out.printf(Locale.ROOT, "%d blocks, %d input, %d output. Median %.3f ms, %.2f ns/input. Range %.3f to %.3f ms.%n",
                BLOCKS, BLOCKS * 24, bench.lines, median, median * 1e6 / (BLOCKS * 24), nanos[0] / 1e6, nanos[20] / 1e6);
    }
}
