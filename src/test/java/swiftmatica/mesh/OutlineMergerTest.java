// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package swiftmatica.mesh;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class OutlineMergerTest {
    private static final int RED = 0xffff0000, BLUE = 0xff0000ff;
    private final List<Line> result = new ArrayList<>();

    private record Line(float x, float y, float z, float u, float v, float w,
                        int color, float width, float nx, float ny, float nz) {}

    private OutlineMerger merger(boolean reduced) {
        return merger(reduced, true);
    }

    private OutlineMerger merger(boolean reduced, boolean join) {
        result.clear();
        return new OutlineMerger(reduced, join, (x, y, z, u, v, w, color, width, nx, ny, nz) ->
                result.add(new Line(x, y, z, u, v, w, color, width, nx, ny, nz)));
    }

    private static void segment(OutlineMerger m, float a, float b, int color) {
        m.edge(a, 0, 0, b, 0, 0, color, 2);
    }

    @Test
    void emptyColumnWritesNothing() {
        merger(false).finish();
        assertTrue(result.isEmpty());
    }

    @Test
    void disablingJoinsStillRemovesDuplicatesOnGridAndModelEdges() {
        var m = merger(false, false);
        segment(m, 0, 1, RED);
        segment(m, 1, 2, RED);
        segment(m, 2, 1, RED);
        m.edge(0, .25f, 0, .5f, .25f, 0, RED, 2);
        m.edge(.5f, .25f, 0, 0, .25f, 0, RED, 2);
        m.edge(.5f, .25f, 0, 1, .25f, 0, RED, 2);
        m.finish();
        assertEquals(4, result.size());
        assertEquals(2, result.stream().filter(l -> l.nx < 0).count());
    }

    @Test
    void ignoresDirectionAndSignedZeroButKeepsTheLastDirectionAndWidth() {
        var m = merger(false);
        segment(m, 0, 1, RED);
        segment(m, 0, 1, RED);
        m.edge(1, -0.0f, 0, -0.0f, 0, 0, RED, 2);
        m.edge(0, 0, 0, 1, 0, 0, BLUE, 3);
        m.finish();
        assertEquals(2, result.size());
        assertEquals(-1, result.getFirst().nx);
        assertEquals(RED, result.getFirst().color);
        assertEquals(3, result.getLast().width);
        assertEquals(BLUE, result.getLast().color);
    }

    @Test
    void lastColorWinsEvenWhenTheFirstColorReturns() {
        for (int last : new int[]{RED, BLUE}) {
            var m = merger(false);
            segment(m, 0, 1, last);
            segment(m, 1, 0, last == RED ? BLUE : RED);
            segment(m, 1, 0, last);
            m.finish();
            assertEquals(1, result.size());
            assertEquals(last, result.getFirst().color);
        }
    }

    @Test
    void lastOccurrenceStaysAfterAnInterveningCrossing() {
        var m = merger(false);
        segment(m, 0, 1, RED);
        segment(m, 1, 2, RED);
        m.edge(1, -1, 0, 1, 1, 0, BLUE, 2);
        segment(m, 1, 0, RED);
        m.finish();
        assertEquals(List.of(RED, BLUE, RED), result.stream().map(Line::color).toList());
    }

    @Test
    void chainsInAnyOrderButStopsAtAGapTurnOrStyleChange() {
        var m = merger(false);
        segment(m, 3, 2, RED);
        segment(m, 0, 1, RED);
        segment(m, 2, 1, RED);
        segment(m, 4, 5, RED);
        m.edge(5, 0, 0, 5, 1, 0, RED, 2);
        m.edge(5, 0, 0, 6, 0, 0, RED, 3);
        segment(m, 6, 7, BLUE);
        m.finish();
        assertEquals(5, result.size());
        assertTrue(result.stream().anyMatch(l -> Math.abs(l.u - l.x) == 3 && l.nx == (l.u - l.x) / 3));
    }

    @Test
    void joinsExactSixteenthsButNeverSnapsNearbyPoints() {
        var m = merger(false);
        float f = 1f / 16;
        m.edge(-f, f, 0, 0, f, 0, RED, 1);
        m.edge(0, f, 0, -f, f, -0f, RED, 1);
        m.edge(f, f, 0, -0f, f, 0, RED, 1);
        m.edge(Math.nextUp(f), f, 0, 2 * f, f, 0, RED, 1);
        m.edge(f, Math.nextUp(f), 0, 2 * f, Math.nextUp(f), 0, RED, 1);
        m.finish();
        assertEquals(3, result.size());
        assertTrue(result.stream().anyMatch(l -> Math.abs(l.u - l.x) == 2 * f));
    }

    @Test
    void rotatedEdgesKeepLocalNormalsAndNeverJoin() {
        var m = merger(false);
        float h = 0.13761f;
        m.modelEdge(4, 353, 0, 0, 0, 0, 1, h, 0, RED, 2);
        m.modelEdge(4, 353, 0, 1, h, 0, 0, 0, 0, RED, 2);
        m.modelEdge(4, 353, 0, 1, h, 0, 2, 2 * h, 0, RED, 2);
        m.edge(1, 2, 3, 1.00001f, 2, 3, RED, 1);
        m.edge(1, 2, 3, 1, 2, 3, RED, 1);
        m.finish();
        assertEquals(2, result.size());
        Line back = result.stream().filter(l -> l.u == 4).findFirst().orElseThrow();
        assertEquals(353 + h, back.y);
        assertEquals(-h * (1f / (float) Math.sqrt(1 + h * h)), back.ny);
    }

    @Test
    void translationRoundingCannotTurnARotatedEdgeIntoAJoinableAxis() {
        var m = merger(false);
        m.modelEdge(0, 350, 0, 0, 0, 0, 1, 0.00001f, 0, RED, 1);
        m.edge(1, 350, 0, 2, 350, 0, RED, 1);
        m.finish();
        assertEquals(2, result.size());
        assertTrue(result.stream().anyMatch(l -> l.ny > 0));
    }

    @Test
    void fractionalNormalThatPacksTo126IsKept() {
        var m = merger(false);
        segment(m, 0, .007f, RED);
        segment(m, .007f, 1, RED);
        m.finish();
        assertEquals(2, result.size());
        assertEquals(126, (int) (result.getFirst().nx * 127));
    }

    @Test
    void laterModelEdgeOnAGridRowCanBlockAJoinOrReplaceAnEdge() {
        var m = merger(false);
        segment(m, 0, 1, RED);
        segment(m, 1, 2, RED);
        segment(m, 0, 2, RED);
        segment(m, 1.5f, .5f, BLUE);
        segment(m, 1, 0, RED);
        m.finish();
        assertEquals(4, result.size());
        assertEquals(List.of(RED, RED, BLUE, RED), result.stream().map(Line::color).toList());
        assertEquals(1, result.stream().filter(l -> Math.abs(l.u - l.x) == 2).count());
        assertEquals(-1, result.getLast().nx);
    }

    @Test
    void joinsAcrossTheGridBoundaryAndAcrossModelSizes() {
        var m = merger(false);
        m.edge(8, 129, 8, 8, 130, 8, RED, 2);
        m.edge(8, 129, 8, 8, 128.5f, 8, RED, 2);
        m.edge(8, 130, 8, 8, 130.0625f, 8, RED, 2);
        segment(m, 1, 0, RED);
        segment(m, -1, 0, RED);
        m.finish();
        assertEquals(2, result.size());
        assertTrue(result.stream().anyMatch(l -> Math.abs(l.v - l.y) == 1.5625f));
        assertTrue(result.stream().anyMatch(l -> Math.abs(l.u - l.x) == 2));
    }

    @Test
    void shiftedRowsAreBoundedFromTheirOwnStartAndNeverWrapBetweenLevels() {
        var m = merger(false);
        for (int y = 127; y >= 95; y--) m.edge(16, y + 1, 16, 16, y, 16, RED, 1);
        m.edge(16, 0, 16, 17, 0, 16, RED, 1);
        m.edge(0, 1, 0, 1, 1, 0, RED, 1);
        m.finish();
        assertEquals(List.of(1, 1, 1, 16, 16), result.stream().map(OutlineMergerTest::length).sorted().toList());
        assertEquals(3, result.stream().filter(l -> l.ny == -1).count());
    }

    @Test
    void reversedDiagonalsShareAKeyAndDifferentWidthsStaySeparate() {
        var m = merger(false);
        m.edge(-0f, 2, 1, 1, 3, 1, RED, 2);
        m.edge(1, 3, 1, 0, 2, 1, BLUE, 2);
        m.edge(0, 2, 1, 1, 3, 1, RED, 3);
        m.finish();
        assertEquals(2, result.size());
        assertEquals(BLUE, result.getFirst().color);
        assertEquals(3, result.getLast().width);
    }

    @Test
    void reducedPreservesBlendingOrderAndMultiplicityIncludingOpaqueEdges() {
        var m = merger(true);
        int translucent = 0x70ff0000;
        segment(m, 1, 0, translucent);
        segment(m, 0, 1, BLUE);
        segment(m, 0, 1, translucent);
        segment(m, 0, 1, BLUE);
        segment(m, 1, 2, BLUE);
        m.finish();
        assertEquals(List.of(translucent, BLUE, translucent, BLUE, BLUE),
                result.stream().map(Line::color).toList());
        assertEquals(-1, result.getFirst().nx);
        assertEquals(1, result.get(2).nx);
    }

    @Test
    void fullCubeAndWallIncludeAllGridLinesAndTheShortEdgesThroughTheWall() {
        checkBox(1, 1, 1, 12);
        checkBox(16, 16, 1, 357);
        checkBox(16, 16, 16, 867);
    }

    @Test
    void culledInteriorLeavesOnlyTheShellOfTheCube() {
        var m = merger(false);
        for (int z = 0; z < 16; z++) {
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    if (x == 0 || y == 0 || z == 0 || x == 15 || y == 15 || z == 15) m.box(x, y, z, RED, 1);
                }
            }
        }
        m.finish();
        assertEquals(3 * (17 * 17 + 13 * 13), result.size());
    }

    private void checkBox(int dx, int dy, int dz, int expected) {
        var m = merger(false);
        for (int z = 0; z < dz; z++) {
            for (int y = 0; y < dy; y++) {
                for (int x = 0; x < dx; x++) m.box(x, y, z, RED, 2);
            }
        }
        m.finish();
        assertEquals(expected, result.size());
        var covered = new HashMap<Unit, Integer>();
        for (var line : result) {
            int n = covered.size();
            paint(covered, line);
            assertEquals(n + length(line), covered.size());
        }
        assertEquals(dx * (dy + 1) * (dz + 1) + dy * (dx + 1) * (dz + 1)
                + dz * (dx + 1) * (dy + 1), covered.size());
    }

    @Test
    void tallColumnDoesNotWrapOrLoseEdges() {
        var m = merger(false);
        for (int y = 0; y < 384; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) m.box(x, y, z, BLUE, 2);
            }
        }
        m.finish();
        assertEquals(2 * 16 * 17 * 385 + 17 * 17 * 384, result.stream().mapToInt(OutlineMergerTest::length).sum());
        assertTrue(result.stream().anyMatch(l -> l.y == 384 || l.v == 384));
    }

    private record Unit(int x, int y, int z, int axis, float width) {}
    private record Span(int x, int y, int z, int u, int v, int w, float width, int color) {}

    private static int length(Line l) {
        return (int) (Math.abs(l.u - l.x) + Math.abs(l.v - l.y) + Math.abs(l.w - l.z));
    }

    private static void paint(Map<Unit, Integer> map, Line l) {
        int axis = l.x != l.u ? 0 : l.y != l.v ? 1 : 2;
        int x = (int) Math.min(l.x, l.u), y = (int) Math.min(l.y, l.v), z = (int) Math.min(l.z, l.w);
        for (int i = 0; i < length(l); i++) {
            map.put(new Unit(x, y, z, axis, l.width), l.color);
            if (axis == 0) x++;
            if (axis == 1) y++;
            if (axis == 2) z++;
        }
    }

    @Test
    void randomUnitGridHasExactlyOneWinnerPerEdge() {
        Random random = new Random(5129);
        var m = merger(false);
        var expected = new HashMap<Unit, Integer>();
        for (int i = 0; i < 60000; i++) {
            int axis = random.nextInt(3);
            int x = random.nextInt(11), y = random.nextInt(20) + 243, z = random.nextInt(11);
            int u = axis == 0 ? x + 1 : x, v = axis == 1 ? y + 1 : y, w = axis == 2 ? z + 1 : z;
            int color = i % 19 < 13 ? RED : BLUE;
            if (random.nextBoolean()) m.edge(x, y, z, u, v, w, color, 2);
            else m.edge(u, v, w, x, y, z, color, 2);
            expected.put(new Unit(x, y, z, axis, 2), color);
        }
        m.finish();
        var actual = new HashMap<Unit, Integer>();
        for (var l : result) paint(actual, l);
        assertEquals(expected.size(), result.stream().mapToInt(OutlineMergerTest::length).sum());
        assertEquals(expected, actual);
    }

    @Test
    void mixedWidthsPartialOverlapsAndReversalsMatchLastWriterPerUnit() {
        Random random = new Random(613752);
        var m = merger(false);
        var expected = new HashMap<Unit, Integer>();
        for (int i = 0; i < 50000; i++) {
            int axis = random.nextInt(3);
            int x = random.nextInt(9), y = random.nextInt(9), z = random.nextInt(9);
            int d = (random.nextBoolean() ? -1 : 1) * (1 + random.nextInt(4));
            int u = axis == 0 ? x + d : x, v = axis == 1 ? y + d : y, w = axis == 2 ? z + d : z;
            int color = random.nextBoolean() ? RED : BLUE;
            float width = random.nextBoolean() ? 1 : 2;
            m.edge(x, y, z, u, v, w, color, width);
            paint(expected, new Line(x, y, z, u, v, w, color, width, 0, 0, 0));
        }
        m.finish();
        var actual = new HashMap<Unit, Integer>();
        var written = new HashSet<Span>();
        for (var l : result) {
            assertTrue(written.add(new Span((int) Math.min(l.x, l.u), (int) Math.min(l.y, l.v),
                    (int) Math.min(l.z, l.w), (int) Math.max(l.x, l.u), (int) Math.max(l.y, l.v),
                    (int) Math.max(l.z, l.w), l.width, l.color)));
            assertEquals((l.u - l.x) / length(l), l.nx);
            assertEquals((l.v - l.y) / length(l), l.ny);
            assertEquals((l.w - l.z) / length(l), l.nz);
            paint(actual, l);
        }
        assertEquals(expected, actual);
    }
}
