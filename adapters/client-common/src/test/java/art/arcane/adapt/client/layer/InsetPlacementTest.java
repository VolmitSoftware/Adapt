package art.arcane.adapt.client.layer;

import art.arcane.adapt.api.viewer.LayerLook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InsetPlacementTest {
    private static final float IRON_GOLEM_HEIGHT = 2.7F;
    private static final float IRON_GOLEM_HALF = 0.7F;
    private static final float EPSILON = 1.0E-4F;

    @Test
    void aChestInsetOnAnIronGolemIsPointFourAcrossAtFiftyFivePercentHeight() {
        InsetPlacement at = InsetPlacement.of(LayerLook.Anchor.CHEST, IRON_GOLEM_HEIGHT, IRON_GOLEM_HALF, 0);

        assertEquals(0.2F, at.halfSize(), EPSILON);
        assertEquals(0.55F * IRON_GOLEM_HEIGHT, at.y(), EPSILON);
        assertEquals(-(IRON_GOLEM_HALF + 0.01F), at.z(), EPSILON);
        assertFalse(at.back());
    }

    @Test
    void theSecondInsetSitsHalfAHundredthInFrontAtTheSameCentre() {
        InsetPlacement first = InsetPlacement.of(LayerLook.Anchor.CHEST, IRON_GOLEM_HEIGHT, IRON_GOLEM_HALF, 0);
        InsetPlacement second = InsetPlacement.of(LayerLook.Anchor.CHEST, IRON_GOLEM_HEIGHT, IRON_GOLEM_HALF, 1);

        assertEquals(first.y(), second.y(), EPSILON);
        assertEquals(first.z() - 0.005F, second.z(), EPSILON);
        assertEquals(first.halfSize(), second.halfSize(), EPSILON);
    }

    @Test
    void theCardScalesWithBodyWidth() {
        assertEquals(0.1F, InsetPlacement.of(LayerLook.Anchor.CHEST, 1.8F, 0.35F, 0).halfSize(), EPSILON);
    }

    @Test
    void aBackInsetFacesBackwardOnTheRearFace() {
        InsetPlacement at = InsetPlacement.of(LayerLook.Anchor.BACK, IRON_GOLEM_HEIGHT, IRON_GOLEM_HALF, 0);

        assertTrue(at.back());
        assertEquals(IRON_GOLEM_HALF + 0.01F, at.z(), EPSILON);
    }
}
