package swiftmatica.kept;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.client.color.item.Dye;
import net.minecraft.client.color.item.TeamColor;
import org.junit.jupiter.api.Test;
import swiftmatica.kept.FrameItem.Look;

class FrameItemTest {

    @Test
    void plainItemsAreStill() {
        assertEquals(Look.STILL, FrameItem.look(true, false, false, false));
    }

    @Test
    void anAnimatedTextureAloneDoesNotChangeTheModel() {
        assertEquals(Look.STILL, FrameItem.look(true, true, false, true));
    }

    @Test
    void enchantedItemsAreDrawnInEveryFrame() {
        assertEquals(Look.SORTED, FrameItem.look(true, true, true, false));
        assertEquals(Look.SORTED, FrameItem.look(true, true, true, true));
    }

    @Test
    void anAnimationWithoutAKnownReasonIsNotKept() {
        assertEquals(Look.UNKNOWN, FrameItem.look(true, true, false, false));
        assertEquals(Look.UNKNOWN, FrameItem.look(false, true, true, false));
    }

    @Test
    void otherModelsCountAsStillUnlessTheGameSaysTheyAreAnimated() {
        assertEquals(Look.STILL, FrameItem.look(false, false, false, false));
    }

    @Test
    void onlyColoursThatComeFromTheItemAreFixed() {
        assertTrue(FrameItem.isFixed(Dye.class));
        assertFalse(FrameItem.isFixed(TeamColor.class));
    }
}
