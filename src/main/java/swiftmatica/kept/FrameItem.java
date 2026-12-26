package swiftmatica.kept;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.item.Constant;
import net.minecraft.client.color.item.CustomModelDataSource;
import net.minecraft.client.color.item.Dye;
import net.minecraft.client.color.item.Firework;
import net.minecraft.client.color.item.GrassColorSource;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.color.item.Potion;
import net.minecraft.client.renderer.item.CompositeModel;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import swiftmatica.mixin.CompositeModelAccessor;
import swiftmatica.mixin.CuboidItemModelAccessor;

/**
 * What can change about the item in a frame. The game calls an item animated when it has the enchantment glint, when its texture
 * is animated, or when its shape changes. The first two leave the vertices as they are, so the model itself has to be looked at.
 *
 * @param sprites animated textures of an item that is otherwise still
 */
record FrameItem(Look look, Set<TextureAtlasSprite> sprites) {

    enum Look {
        /** The vertices stay the same and do not have to be sorted. */
        STILL,
        /** The model stays the same, but drawing it depends on the camera or the time. */
        SORTED,
        /** It may be a different model in the next frame. */
        UNKNOWN
    }

    static FrameItem of(ItemStack stack, boolean animated) {
        Set<TextureAtlasSprite> sprites = new HashSet<>();
        boolean known = stack.isEmpty() || inspect(model(stack), sprites);
        Look look = look(known, animated, stack.hasFoil(), !sprites.isEmpty());
        boolean needsUnknownSodium = !sprites.isEmpty() && !AnimatedSprites.supported();
        return new FrameItem(look == Look.STILL && needsUnknownSodium ? Look.SORTED : look, Set.copyOf(sprites));
    }

    /** See-through items are not told apart here: {@link ModelCapture} refuses them, and then they count as sorted. */
    static Look look(boolean known, boolean animated, boolean foil, boolean animatedSprite) {
        boolean explained = known && animated == (foil || animatedSprite);
        if (!explained) {
            return animated ? Look.UNKNOWN : Look.STILL;
        }
        return foil ? Look.SORTED : Look.STILL;
    }

    private static ItemModel model(ItemStack stack) {
        Identifier id = stack.get(DataComponents.ITEM_MODEL);
        return id == null ? null : Minecraft.getInstance().getModelManager().getItemModel(id);
    }

    /** Only plain models: one that picks between others can pick a still one now and another one later. */
    private static boolean inspect(ItemModel model, Set<TextureAtlasSprite> sprites) {
        if (model != null && model.getClass() == CompositeModel.class) {
            return ((CompositeModelAccessor) model).swiftmatica$models().stream().allMatch(part -> inspect(part, sprites));
        }
        return model != null && model.getClass() == CuboidItemModelWrapper.class && inspectQuads((CuboidItemModelAccessor) model, sprites);
    }

    private static boolean inspectQuads(CuboidItemModelAccessor model, Set<TextureAtlasSprite> sprites) {
        ItemQuads quads = model.swiftmatica$quads();
        // A model without quads of its own can still get some from another mod.
        if (quads.all().isEmpty() || !model.swiftmatica$tints().stream().map(ItemTintSource::getClass).allMatch(FrameItem::isFixed)) {
            return false;
        }
        for (BakedQuad quad : quads.all()) {
            if (!OffsetPipelines.defaultTexturing(quad.materialInfo().itemRenderType())) {
                return false;
            }
            TextureAtlasSprite sprite = quad.materialInfo().sprite();
            if (sprite.isAnimated()) {
                sprites.add(sprite);
            }
        }
        return true;
    }

    /** These take their colour from the item alone; others look at the team or the world. */
    static boolean isFixed(Class<? extends ItemTintSource> tint) {
        return tint == Constant.class || tint == GrassColorSource.class || tint == CustomModelDataSource.class
                || tint == Dye.class || tint == Firework.class || tint == Potion.class;
    }
}
