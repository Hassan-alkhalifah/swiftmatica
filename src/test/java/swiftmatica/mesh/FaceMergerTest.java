package swiftmatica.mesh;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class FaceMergerTest {

    private static final int BLUE = 0x2C33B3E6, RED = 0x4CE63333;

    private record Quad(float[] corners, int color) {
    }

    @Test
    void aWallBecomesOneRectanglePerSide() {
        List<Quad> in = new ArrayList<>();
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                in.add(side(x, y, 3, 5, BLUE));
            }
        }
        List<Quad> out = merge(in);
        assertEquals(1, out.size());
        assertEquals(layers(in), layers(out));
    }

    @Test
    void aSolidCubeKeepsTheFacesBetweenItsBlocks() {
        List<Quad> in = new ArrayList<>();
        for (int i = 0; i < 4096; i++) {
            for (int direction = 0; direction < 6; direction++) {
                in.add(side(i & 15, i >> 8, i >> 4 & 15, direction, BLUE));
            }
        }
        List<Quad> out = merge(in);
        assertEquals(96, out.size());
        assertEquals(layers(in), layers(out));
    }

    @Test
    void twoFacesInTheSamePlaceStayTwoLayers() {
        List<Quad> in = List.of(side(1, 1, 1, 0, BLUE), side(1, 1, 1, 0, BLUE), side(1, 2, 1, 0, BLUE));
        List<Quad> out = merge(in);
        assertEquals(2, out.size());
        assertEquals(layers(in), layers(out));
    }

    @Test
    void coloursKeepTheirOrder() {
        List<Quad> in = List.of(side(1, 1, 1, 0, BLUE), side(1, 1, 2, 0, RED), side(1, 1, 3, 0, BLUE), side(1, 1, 4, 0, BLUE));
        List<Quad> out = merge(in);
        assertEquals(List.of(BLUE, RED, BLUE), out.stream().map(Quad::color).toList());
        assertEquals(layers(in), layers(out));
    }

    @Test
    void facesOfPartialOrTurnedBlocksPassThroughUnchanged() {
        float[] slab = {0, 0.5f, 0, 0, 0.5f, 1, 1, 0.5f, 1, 1, 0.5f, 0};
        float[] half = {0, 0, 0, 0, 0.5f, 0, 1, 0.5f, 0, 1, 0, 0};
        float[] turned = {0, 0, 0, 0, 1, 0, 0.7f, 1, 0.7f, 0.7f, 0, 0.7f};
        float[] twisted = {0, 0, 0, 1, 1, 0, 1, 0, 0, 0, 1, 0};
        float[] outside = {-1, 0, 0, -1, 1, 0, 0, 1, 0, 0, 0, 0};
        for (float[] shape : List.of(slab, half, turned, twisted, outside)) {
            List<Quad> out = merge(List.of(new Quad(shape, BLUE)));
            assertEquals(1, out.size());
            assertArrayEquals(shape, out.getFirst().corners(), Arrays.toString(shape));
        }
    }

    @Test
    void randomBuildsKeepEveryLayer() {
        for (int seed = 0; seed < 60; seed++) {
            Random random = new Random(seed);
            int height = 1 + random.nextInt(70);
            List<Quad> in = new ArrayList<>();
            for (int i = 0; i < 6000; i++) {
                int color = random.nextInt(500) == 0 ? RED : BLUE;
                in.add(side(random.nextInt(16), random.nextInt(height), random.nextInt(1 + seed % 16), random.nextInt(6), color));
            }
            List<Quad> out = merge(in);
            assertEquals(layers(in), layers(out), "seed " + seed);
        }
    }

    @Test
    void theCheckNoticesMissingExtraAndSwappedFaces() {
        List<Quad> good = List.of(side(1, 1, 1, 0, BLUE), side(1, 1, 1, 0, RED));
        assertNotEquals(layers(good), layers(good.subList(0, 1)));
        assertNotEquals(layers(good), layers(List.of(good.get(0), good.get(1), good.get(1))));
        assertNotEquals(layers(good), layers(good.reversed()));
        assertNotEquals(layers(good.subList(0, 1)), layers(List.of(side(0, 1, 1, 1, BLUE))));
    }

    private static List<Quad> merge(List<Quad> in) {
        List<Float> numbers = new ArrayList<>();
        List<Quad> out = new ArrayList<>();
        FaceMerger merger = new FaceMerger((x, y, z, color) -> {
            numbers.addAll(List.of(x, y, z));
            if (numbers.size() == 12) {
                float[] corners = new float[12];
                for (int i = 0; i < 12; i++) {
                    corners[i] = numbers.get(i);
                }
                out.add(new Quad(corners, color));
                numbers.clear();
            }
        });
        in.forEach(quad -> merger.face(quad.corners(), quad.color()));
        merger.finish();
        assertEquals(0, numbers.size());
        return out;
    }

    /** One side of a block; 0 and 1 look along x, 2 and 3 along y, 4 and 5 along z, the odd ones in the positive direction. */
    private static Quad side(int x, int y, int z, int direction, int color) {
        int normal = direction / 2, u = (normal + 1) % 3, v = (normal + 2) % 3;
        boolean positive = direction % 2 == 1;
        int[][] corners = positive ? new int[][] {{0, 0}, {1, 0}, {1, 1}, {0, 1}} : new int[][] {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
        float[] p = new float[12];
        for (int i = 0; i < 4; i++) {
            float[] at = {x, y, z};
            at[normal] += positive ? 1 : 0;
            at[u] += corners[i][0];
            at[v] += corners[i][1];
            System.arraycopy(at, 0, p, 3 * i, 3);
        }
        return new Quad(p, color);
    }

    /** For every unit of area and side it is seen from: which colour sequences cover it, one entry per layer. */
    private static Map<List<Integer>, List<Integer>> layers(List<Quad> quads) {
        Map<List<Integer>, List<Integer>> layers = new HashMap<>();
        int run = 0, last = 0;
        for (Quad quad : quads) {
            if (quad.color() != last) {
                run++;
                last = quad.color();
            }
            float[] p = quad.corners();
            int normal = p[0] == p[3] && p[0] == p[6] ? 0 : p[1] == p[4] && p[1] == p[7] ? 1 : 2;
            int u = (normal + 1) % 3, v = (normal + 2) % 3;
            float turn = (p[3 + u] - p[u]) * (p[6 + v] - p[3 + v]) - (p[3 + v] - p[v]) * (p[6 + u] - p[3 + u]);
            for (int i = (int) Math.min(p[u], p[6 + u]); i < Math.max(p[u], p[6 + u]); i++) {
                for (int j = (int) Math.min(p[v], p[6 + v]); j < Math.max(p[v], p[6 + v]); j++) {
                    layers.computeIfAbsent(List.of(normal, (int) p[normal], turn > 0 ? 1 : 0, i, j), key -> new ArrayList<>())
                            .add(run * 31 + quad.color());
                }
            }
        }
        return layers;
    }
}
