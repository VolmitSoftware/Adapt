package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActorReachTest {
    private static final Vec3 FEET = new Vec3(10.0D, 64.0D, -4.0D);

    @Test
    void aCueAtTheFeetIsThePlayers() {
        assertTrue(ActorReach.near(FEET, FEET, 1.8D));
    }

    @Test
    void aCueAtTheServersHandPointIsThePlayers() {
        Vec3 hand = FEET.add(FxAnchors.HAND_SIDE, FxAnchors.HAND_HEIGHT, FxAnchors.HAND_FORWARD);

        assertTrue(ActorReach.near(hand, FEET, 1.8D));
    }

    @Test
    void aCueAtTheServersContactOrHandPointOnTheOtherSideIsThePlayers() {
        assertTrue(ActorReach.near(FEET.add(-FxAnchors.HAND_SIDE, FxAnchors.HAND_HEIGHT, -FxAnchors.HAND_FORWARD), FEET,
                1.8D));
    }

    @Test
    void aCueAStepAwayOrOverheadIsNot() {
        assertFalse(ActorReach.near(FEET.add(1.5D, 0.0D, 0.0D), FEET, 1.8D));
        assertFalse(ActorReach.near(FEET.add(0.0D, 3.0D, 0.0D), FEET, 1.8D));
    }
}
