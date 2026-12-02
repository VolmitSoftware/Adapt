package art.arcane.adapt.client.input;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.KeyDefault;
import art.arcane.adapt.api.input.KeyModifier;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.platform.value.Id;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Two bindings of one skill on keys of their own may conflict; following bindings and other skills never do. */
class BindingConflictTest {
    private static final Id ENCHANTING = Id.of("adapt", "enchanting");
    private static final Id CHRONOS = Id.of("adapt", "chronos");

    @Test
    void ownKeysInOneSkillAreContestedWhileFollowedOnesAndOtherSkillsAreNot() {
        Id glimpse = add("conflict/fate_glimpse", ENCHANTING, VanillaAction.USE);
        Id script = add("conflict/knuckle_script", ENCHANTING, null);
        Id soulLink = add("conflict/soul_link", ENCHANTING, null);
        Id rewind = add("conflict/rewind", CHRONOS, null);

        assertTrue(BindingKeys.contested(script, soulLink));
        assertFalse(BindingKeys.contested(script, script));
        assertFalse(BindingKeys.contested(glimpse, script));
        assertFalse(BindingKeys.contested(script, rewind));
    }

    private static Id add(String path, Id skill, VanillaAction follows) {
        Binding.Builder builder = follows == null ? Binding.builder(Id.of("adapt", path), KeyDefault.of("key.keyboard.g"))
                : Binding.builder(Id.of("adapt", path), follows);
        Binding binding = builder.category(skill).build();
        BindingKeys.add(binding, new Key(binding));
        return binding.id();
    }

    private static final class Key implements BoundKey {
        private InputConstants.Key key;
        private KeyModifier modifier = KeyModifier.NONE;

        private Key(Binding binding) {
            key = BindingKeys.defaultKey(binding);
        }

        @Override
        public KeyMapping mapping() {
            return null;
        }

        @Override
        public InputConstants.Key key() {
            return key;
        }

        @Override
        public KeyModifier modifier() {
            return modifier;
        }

        @Override
        public void bind(InputConstants.Key bound, KeyModifier held) {
            key = bound;
            modifier = held;
        }

        @Override
        public boolean keepsModifier() {
            return true;
        }
    }
}
