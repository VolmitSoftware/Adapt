package art.arcane.adapt.client.input;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BindingOwnersTest {
    @Test
    void aMutatedAdaptationPageFindsTheSignatureOfItsSlot() {
        assertEquals(Id.of("adapt", "mutated/swords/adapt/stealth/signature/first"),
                BindingKeys.signature(Id.of("adapt", "mutated/swords/adapt/stealth/first")));
    }

    @Test
    void aPlainAdaptationHasNoSignature() {
        assertNull(BindingKeys.signature(Id.of("adapt", "rift-gate")));
    }

    @Test
    void aBindingListsEachOwnerOnce() {
        Id a = Id.of("adapt", "chronos-rewind");
        Id b = Id.of("adapt", "chronos-recall");
        Binding binding = Binding.builder(Id.of("adapt", "chronos/rewind"), VanillaAction.SWAP_HANDS)
                .owner(a).owner(b).owner(a).build();
        assertEquals(List.of(a, b), binding.owners());
        assertTrue(binding.ownedBy(b));
        assertFalse(binding.ownedBy(Id.of("adapt", "chronos-other")));
    }
}
