package art.arcane.adapt.mod.registry.entity;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DecoyOwnerTest {
    private static final UUID OWNER = UUID.fromString("0f0e0d0c-0b0a-0908-0706-050403020100");

    @Test
    void ownerAndMimicRoundTrip() {
        String encoded = DecoyOwner.encode(OWNER, true);
        assertEquals(OWNER, DecoyOwner.owner(encoded));
        assertTrue(DecoyOwner.mimics(encoded));
        assertFalse(DecoyOwner.mimics(DecoyOwner.encode(OWNER, false)));
    }

    @Test
    void emptyOrMalformedHasNoOwner() {
        assertNull(DecoyOwner.owner(""));
        assertNull(DecoyOwner.owner("not-a-uuid;m"));
        assertFalse(DecoyOwner.mimics("not-a-uuid;m"));
    }
}
