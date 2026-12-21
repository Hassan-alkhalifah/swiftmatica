package swiftmatica.kept;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/**
 * The kept models of one box of the world.
 *
 * @param origin vertices are stored relative to this block, so they stay precise far from the world's centre
 * @param bounds box around the models, for the on-screen check
 */
record KeptCell(BlockPos origin, AABB bounds, List<KeptPart> parts) implements AutoCloseable {

    KeptCell {
        parts = List.copyOf(parts);
    }

    @Override
    public void close() {
        parts.forEach(KeptPart::close);
    }
}
