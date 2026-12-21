package schematicfastload;

import java.util.HashMap;
import java.util.Map;

/**
 * Answers whether a block's 16x16x16 section is on screen, testing each section only once. Make a new one per frame.
 * Testing sections instead of single chests keeps the cost low for storage rooms with thousands of containers.
 */
public final class SectionCuller {

    /** Is any part of this box on screen? */
    @FunctionalInterface
    public interface BoxTest {
        boolean isVisible(double minX, double minY, double minZ, double maxX, double maxY, double maxZ);
    }

    /** Extra blocks around the section, because some models (double chests, banners) reach past their own block. */
    public static final double MARGIN = 2.0;

    private static final int SECTION_BITS = 4;
    private static final int SECTION_SIZE = 1 << SECTION_BITS;
    /** World edges are +-30,000,000 blocks, so section X and Z fit in 22 bits; the 20 left over are for Y. */
    private static final long HORIZONTAL_MASK = (1L << 22) - 1;
    private static final long VERTICAL_MASK = (1L << 20) - 1;

    private final BoxTest view;
    private final Map<Long, Boolean> answers = new HashMap<>();
    private long lastKey;
    private boolean lastAnswer;
    private boolean hasLast;

    public SectionCuller(BoxTest view) {
        this.view = view;
    }

    public boolean inView(int blockX, int blockY, int blockZ) {
        int sectionX = blockX >> SECTION_BITS;
        int sectionY = blockY >> SECTION_BITS;
        int sectionZ = blockZ >> SECTION_BITS;
        long key = (sectionX & HORIZONTAL_MASK) << 42 | (sectionZ & HORIZONTAL_MASK) << 20 | (sectionY & VERTICAL_MASK);
        if (!hasLast || key != lastKey) {
            lastAnswer = answers.computeIfAbsent(key, k -> testSection(sectionX, sectionY, sectionZ));
            lastKey = key;
            hasLast = true;
        }
        return lastAnswer;
    }

    private boolean testSection(int sectionX, int sectionY, int sectionZ) {
        double minX = (sectionX << SECTION_BITS) - MARGIN;
        double minY = (sectionY << SECTION_BITS) - MARGIN;
        double minZ = (sectionZ << SECTION_BITS) - MARGIN;
        double size = SECTION_SIZE + 2 * MARGIN;
        return view.isVisible(minX, minY, minZ, minX + size, minY + size, minZ + size);
    }
}
