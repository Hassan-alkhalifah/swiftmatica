package swiftmatica.kept;

import net.minecraft.core.Direction;

/**
 * Everything a column's kept meshes depend on. When any part differs from the last frame, the column is drawn the normal
 * way until it has been made again, so an old mesh is never shown.
 *
 * @param content  changes when the schematic's chunk is rebuilt or one of its item frames changes
 * @param layers   Litematica's visible layers
 * @param light    Litematica's fake light level
 */
record ColumnKey(long content, Layers layers, int light) {

    record Layers(String mode, Direction.Axis axis, int min, int max) {
    }
}
