package swiftmatica.kept;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.collect.ImmutableList;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

class KeptColumnsTest {
    private static final ImmutableList<String> ALL = ImmutableList.of("a", "hidden", "b");
    private static final Predicate<String> IN_LAYERS = name -> !name.equals("hidden");

    /** Nothing here can be kept, and finding that out takes longer than one frame may spend on it. */
    private static final class Slow implements KeepableModels<String> {
        @Override
        public BlockPos position(String object) {
            return BlockPos.ZERO;
        }

        @Override
        public AABB bounds(String object) {
            return new AABB(BlockPos.ZERO);
        }

        @Override
        public boolean canKeep(String object) {
            try {
                Thread.sleep(4);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            return false;
        }

        @Override
        public boolean capture(String object, CellBuilder builder, ModelCapture capture) {
            throw new AssertionError("canKeep said no");
        }
    }

    private final KeptColumns<String, Slow> columns = new KeptColumns<>(Slow::new);

    private static ColumnKey key(int version) {
        return new ColumnKey(version, new ColumnKey.Layers("all", Direction.Axis.Y, 0, 0), 0);
    }

    /** @return whether the column is finished; until then the list comes back as it is */
    private boolean finished(int chunk, int version) {
        var left = columns.select(new ChunkPos(chunk, 0), key(version), ALL, IN_LAYERS, null, null, System.nanoTime());
        if (left != ALL) {
            assertEquals(ImmutableList.of("a", "b"), left);
        }
        return left != ALL;
    }

    @Test
    void oneColumnTakesSeveralFrames() {
        int frames = 0;
        boolean done = false;
        while (!done && frames < 10) {
            columns.begin(System.nanoTime());
            done = finished(1, 0);
            frames++;
        }
        assertTrue(done && frames > 1, "frames " + frames);
    }

    @Test
    void columnThatAlwaysChangesDoesNotHoldUpTheOthers() {
        boolean done = false;
        for (int frame = 0; frame < 12 && !done; frame++) {
            columns.begin(System.nanoTime());
            finished(2, frame);
            done = finished(1, 0);
        }
        assertTrue(done);
    }
}
