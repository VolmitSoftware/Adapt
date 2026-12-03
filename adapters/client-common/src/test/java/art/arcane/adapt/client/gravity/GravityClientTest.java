package art.arcane.adapt.client.gravity;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GravityClientTest {
    @Test
    void facingFollowsTheVanillaYawQuarters() {
        assertEquals(0, GravityClient.facing(0.0F));
        assertEquals(1, GravityClient.facing(91.0F));
        assertEquals(2, GravityClient.facing(-180.0F));
        assertEquals(3, GravityClient.facing(-90.0F));
    }

    @Test
    void takesOnlyTheFourGravityBindings() {
        assertFalse(GravityClient.handles(Id.adapt("architect/gravity_flip")));
        assertFalse(GravityClient.handles(Id.adapt("architect/gravity_home")));
        assertTrue(GravityClient.handles(Id.adapt("architect/gravity_right")));
        assertFalse(GravityClient.handles(Id.adapt("agility/wall_jump")));
    }

    @Test
    void sneakReleaseReportsAModifierHoldOnce() {
        GravityClient.init();
        GravityClient.record(Id.adapt("architect/gravity_ahead"), false);
        assertFalse(GravityClient.modifierHold());
        GravityClient.record(Id.adapt("architect/gravity_left"), true);
        assertTrue(GravityClient.sneakReleased());
        assertFalse(GravityClient.sneakReleased());
    }
}
