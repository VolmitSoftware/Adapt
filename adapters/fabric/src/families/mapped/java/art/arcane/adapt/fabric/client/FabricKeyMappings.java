package art.arcane.adapt.fabric.client;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.KeyModifier;
import art.arcane.adapt.client.ShiftChord;
import art.arcane.adapt.client.input.BindingKeys;
import art.arcane.adapt.client.input.BoundKey;
import art.arcane.adapt.platform.value.Id;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Registers one key mapping per declared binding with Fabric, before options load. Fabric has no key modifiers, so a
 * mapping keeps its own and shows it in Controls; Adapt reads the keys directly, so these mappings stay out of the
 * vanilla key table and never take a key from the vanilla action they share it with.
 */
public final class FabricKeyMappings {
    private static final List<Mapping> MAPPINGS = new ArrayList<>();
    private FabricKeyMappings() {
    }

    /** Called from the client entry point, after {@code ClientPlatform.start}. */
    public static void register() {
        for (Binding binding : BindingKeys.declared()) {
            Id skill = binding.category();
            Mapping mapping = new Mapping(binding, "key.categories." + skill.namespace() + "." + skill.path());
            BindingKeys.add(binding, mapping);
            MAPPINGS.add(mapping);
            KeyBindingHelper.registerKeyBinding(mapping);
        }
    }

    /**
     * Whether a press of {@code key} belongs to a binding chorded on it whose modifier is held, so vanilla must not act
     * on it: Shift + / opens the skills, not the chat.
     */
    public static boolean claim(InputConstants.Key key) {
        for (Mapping mapping : MAPPINGS) {
            if (mapping.modifier != KeyModifier.NONE && mapping.key().equals(key) && BindingKeys.held(mapping.modifier)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the mapping stays out of the vanilla key table. */
    public static boolean keepOut(KeyMapping mapping) {
        return mapping instanceof Mapping;
    }

    /**
     * Whether Controls must not draw the two as a conflict: a binding that follows a vanilla action shares its key by
     * design, and a chord differs from the plain key it sits on. Two bindings of one skill on keys of their own do
     * conflict once their key and modifier match.
     */
    public static boolean distinct(KeyMapping first, KeyMapping second) {
        if (!(first instanceof Mapping) && !(second instanceof Mapping)) {
            return false;
        }
        if (first instanceof Mapping one && second instanceof Mapping two
                && BindingKeys.contested(one.binding.id(), two.binding.id())) {
            return one.modifier != two.modifier;
        }
        return follows(first) || follows(second) || modifier(first) != modifier(second);
    }

    private static boolean follows(KeyMapping mapping) {
        return mapping instanceof Mapping adapt && adapt.binding.follows() != null;
    }

    private static KeyModifier modifier(KeyMapping mapping) {
        return mapping instanceof Mapping adapt ? adapt.modifier : KeyModifier.NONE;
    }

    static Component withModifier(KeyModifier modifier, Component key) {
        return switch (modifier) {
            case NONE -> key;
            case SHIFT -> Component.translatable(ShiftChord.LABEL, key);
            case CONTROL -> Component.translatable("key.keyboard.left.control").append(" + ").append(key);
            case ALT -> Component.translatable("key.keyboard.left.alt").append(" + ").append(key);
        };
    }

    /** A declared binding's mapping. */
    public static final class Mapping extends KeyMapping implements BoundKey {
        private final Binding binding;
        private KeyModifier modifier;
        private InputConstants.Key current;

        private Mapping(Binding binding, String category) {
            super(binding.nameKey(), BindingKeys.defaultKey(binding).getType(), BindingKeys.defaultKey(binding).getValue(),
                category);
            this.binding = binding;
            this.modifier = BindingKeys.defaultModifier(binding);
            this.current = BindingKeys.defaultKey(binding);
        }

        @Override
        public KeyMapping mapping() {
            return this;
        }

        @Override
        public InputConstants.Key key() {
            return current;
        }

        @Override
        public void setKey(InputConstants.Key bound) {
            super.setKey(bound);
            current = bound;
        }

        @Override
        public KeyModifier modifier() {
            return modifier;
        }

        @Override
        public void bind(InputConstants.Key bound, KeyModifier held) {
            setKey(bound);
            modifier = held;
        }

        @Override
        public boolean keepsModifier() {
            return true;
        }

        @Override
        public boolean isDefault() {
            return super.isDefault() && modifier == BindingKeys.defaultModifier(binding);
        }

        @Override
        public Component getTranslatedKeyMessage() {
            return withModifier(modifier, super.getTranslatedKeyMessage());
        }
    }
}
