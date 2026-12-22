// SPDX-License-Identifier: LGPL-3.0-only
// Based on the drawing code of Litematica (https://github.com/sakura-ryoko/litematica), LGPL-3.0; written for Swiftmatica in December 2026.
package fi.dy.masa.litematica.render.schematic;

import fi.dy.masa.litematica.render.schematic.cache.ChunkCacheSchematic;
import java.util.function.Consumer;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import swiftmatica.mixin.ChunkCacheAccess;

/** SectionCopy's palette strategy, without a reference to a Level, chunk, or entity. */
final class FrozenRegion implements BlockAndTintGetter {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private final PalettedContainer<BlockState>[] sections;
    private final int startX, startZ, minY, height;
    private final CardinalLighting lighting;
    private final int fakeLight;
    private final int low;
    private final byte[] lights;

    @SuppressWarnings("unchecked")
    FrozenRegion(ChunkCacheSchematic source, int bottom, int top, int fakeLight) {
        var view = (ChunkCacheAccess) source;
        startX = view.swiftmatica$startX();
        startZ = view.swiftmatica$startZ();
        minY = source.getMinY();
        height = source.getHeight();
        lighting = source.cardinalLighting();
        this.fakeLight = fakeLight;
        sections = (PalettedContainer<BlockState>[]) new PalettedContainer<?>[9 * (height >> 4)];
        low = bottom - 2;
        lights = fakeLight < 0 ? copyLight(source, top + 2) : null;
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                copy(view.swiftmatica$chunks()[x][z], x + z * 3, low, top + 2);
            }
        }
    }

    private void copy(LevelChunk chunk, int index, int bottom, int top) {
        if (chunk instanceof EmptyLevelChunk) return;
        var source = chunk.getSections();
        int end = Math.min((top - minY) >> 4, source.length - 1);
        for (int i = Math.max(0, (bottom - minY) >> 4); i <= end; i++) {
            if (!source[i].hasOnlyAir()) sections[index + i * 9] = source[i].getStates().copy();
        }
    }

    private byte[] copyLight(ChunkCacheSchematic source, int high) {
        byte[] values = new byte[20 * 20 * (high - low + 1)];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = low; y <= high; y++) {
            for (int z = 0; z < 20; z++) {
                for (int x = 0; x < 20; x++) {
                    pos.set(startX * 16 + 14 + x, y, startZ * 16 + 14 + z);
                    values[(y - low) * 400 + z * 20 + x] = (byte) (source.getBrightness(LightLayer.BLOCK, pos)
                            | source.getBrightness(LightLayer.SKY, pos) << 4);
                }
            }
        }
        return values;
    }

    void visitPalette(boolean centerOnly, Consumer<BlockState> visitor) {
        for (int i = centerOnly ? 4 : 0; i < sections.length; i += centerOnly ? 9 : 1) {
            var section = sections[i];
            if (section == null) continue;
            // A global palette contains the entire registry.
            if (section.bitsPerEntry() > 8) section.getAll(visitor);
            else section.forEachInPalette(visitor);
        }
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        int x = (pos.getX() >> 4) - startX;
        int z = (pos.getZ() >> 4) - startZ;
        int y = pos.getY() - minY;
        if (x < 0 || x >= 3 || z < 0 || z >= 3 || y < 0 || y >= height) return AIR;
        var section = sections[x + z * 3 + (y >> 4) * 9];
        return section == null ? AIR : section.get(pos.getX() & 15, y & 15, pos.getZ() & 15);
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        if (lights == null) return fakeLight;
        int x = pos.getX() - startX * 16 - 14;
        int z = pos.getZ() - startZ * 16 - 14;
        int index = (pos.getY() - low) * 400 + z * 20 + x;
        int light = lights[index] & 255;
        return layer == LightLayer.BLOCK ? light & 15 : light >> 4;
    }

    int localIndex(BlockPos pos) {
        return (pos.getY() - minY) * 256 + (pos.getZ() & 15) * 16 + (pos.getX() & 15);
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        throw new UnsupportedOperationException("Model requires an uncaptured biome tint");
    }

    @Override public int getHeight() { return height; }
    @Override public int getMinY() { return minY; }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    @Override public CardinalLighting cardinalLighting() { return lighting; }

    @Override
    public LevelLightEngine getLightEngine() {
        throw new UnsupportedOperationException("Model requires a live light engine");
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        // Vanilla uses the closed, full-block shape when no shulker entity is present.
        if (getBlockState(pos).getBlock() instanceof ShulkerBoxBlock) return null;
        throw new UnsupportedOperationException("Model requires a live block entity");
    }
}
