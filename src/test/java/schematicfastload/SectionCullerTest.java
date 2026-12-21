package schematicfastload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SectionCullerTest {

    private record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
    }

    @Test
    @DisplayName("the view test runs once per section, however many blocks are asked about")
    void inView_sameSection_testsOnce() {
        List<Box> asked = new ArrayList<>();
        SectionCuller culler = new SectionCuller((a, b, c, d, e, f) -> asked.add(new Box(a, b, c, d, e, f)));
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                assertTrue(culler.inView(x, y, 15 - x));
            }
        }
        assertEquals(1, asked.size());
    }

    @Test
    @DisplayName("returning to an earlier section reuses its answer")
    void inView_backAndForth_testsEachSectionOnce() {
        List<Box> asked = new ArrayList<>();
        SectionCuller culler = new SectionCuller((a, b, c, d, e, f) -> asked.add(new Box(a, b, c, d, e, f)));
        for (int i = 0; i < 10; i++) {
            culler.inView(0, 0, 0);
            culler.inView(0, 16, 0);
            culler.inView(16, 0, 0);
            culler.inView(0, 0, 16);
        }
        assertEquals(4, asked.size());
    }

    @ParameterizedTest(name = "block {0},{1},{2} is in the section starting at {3},{4},{5}")
    @CsvSource({
        "0,0,0, 0,0,0",
        "15,15,15, 0,0,0",
        "16,31,17, 16,16,16",
        "-1,-64,-16, -16,-64,-16",
        "-17,-1,29999999, -32,-16,29999984",
        "-30000000,319,-30000000, -30000000,304,-30000000"
    })
    @DisplayName("the tested box is the whole section plus the margin, also below zero")
    void inView_box_coversSectionAndMargin(int x, int y, int z, int minX, int minY, int minZ) {
        List<Box> asked = new ArrayList<>();
        new SectionCuller((a, b, c, d, e, f) -> asked.add(new Box(a, b, c, d, e, f))).inView(x, y, z);
        double m = SectionCuller.MARGIN;
        assertEquals(List.of(new Box(minX - m, minY - m, minZ - m, minX + 16 + m, minY + 16 + m, minZ + 16 + m)), asked);
    }

    @Test
    @DisplayName("each section keeps its own answer")
    void inView_mixedAnswers_areNotConfused() {
        SectionCuller culler = new SectionCuller((minX, minY, minZ, maxX, maxY, maxZ) -> minX > 0);
        for (int i = 0; i < 3; i++) {
            assertFalse(culler.inView(5, 70, 5));
            assertTrue(culler.inView(40, 70, 5));
            assertFalse(culler.inView(-40, 70, 5));
        }
    }

    @Test
    @DisplayName("sections far apart never share an answer")
    void inView_distantSections_haveDistinctKeys() {
        List<Box> asked = new ArrayList<>();
        SectionCuller culler = new SectionCuller((a, b, c, d, e, f) -> asked.add(new Box(a, b, c, d, e, f)));
        int[] horizontal = {-30_000_000, -16, 0, 16, 29_999_984};
        int[] vertical = {-2032, -64, 0, 304, 2016};
        for (int x : horizontal) {
            for (int y : vertical) {
                for (int z : horizontal) {
                    culler.inView(x, y, z);
                }
            }
        }
        assertEquals(horizontal.length * vertical.length * horizontal.length, asked.size());
    }
}
