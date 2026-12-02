package art.arcane.adapt.neoforge.client;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.client.input.BindingKeys;
import art.arcane.adapt.client.input.BoundKey;
import art.arcane.adapt.platform.value.Id;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Registers one key mapping per declared binding with NeoForge, before options load. Modifiers are NeoForge's own; a binding
 * that follows a vanilla action gets a conflict context that never conflicts, since it shares that action's key by
 * design. Two bindings of one skill on keys of their own conflict.
 */
public final class NeoForgeKeyMappings {
    private static final Map<Id, KeyMapping.Category> CATEGORIES = new HashMap<>();

    private NeoForgeKeyMappings() {
    }

    /** Called from the client entry point, after {@code ClientPlatform.start}. */
    public static void register(IEventBus modBus) {
        List<KeyMapping> made = new ArrayList<>();
        for (Binding binding : BindingKeys.declared()) {
            Mapping mapping = new Mapping(binding, CATEGORIES.computeIfAbsent(binding.category(),
                (Id skill) -> KeyMapping.Category.register(Identifier.fromNamespaceAndPath(skill.namespace(), skill.path()))));
            BindingKeys.add(binding, mapping);
            made.add(mapping);
        }
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            for (KeyMapping mapping : made) {
                event.register(mapping);
            }
        });
    }

    static KeyModifier neoforge(art.arcane.adapt.api.input.KeyModifier modifier) {
        return switch (modifier) {
            case NONE -> KeyModifier.NONE;
            case SHIFT -> KeyModifier.SHIFT;
            case CONTROL -> KeyModifier.CONTROL;
            case ALT -> KeyModifier.ALT;
        };
    }

    static art.arcane.adapt.api.input.KeyModifier adapt(KeyModifier modifier) {
        return switch (modifier) {
            case SHIFT -> art.arcane.adapt.api.input.KeyModifier.SHIFT;
            case CONTROL -> art.arcane.adapt.api.input.KeyModifier.CONTROL;
            case ALT -> art.arcane.adapt.api.input.KeyModifier.ALT;
            default -> art.arcane.adapt.api.input.KeyModifier.NONE;
        };
    }

    static IKeyConflictContext context(Binding binding) {
        return new Context(binding);
    }

    /**
     * In game like Controls' own keys. A binding that follows a vanilla action never conflicts, since it shares that
     * action's key by design; two bindings of one skill on keys of their own do.
     */
    private record Context(Binding binding) implements IKeyConflictContext {
        @Override
        public boolean isActive() {
            return KeyConflictContext.IN_GAME.isActive();
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            if (other instanceof Context adapt) {
                return binding.follows() == null && adapt.binding.follows() == null
                    || BindingKeys.contested(binding.id(), adapt.binding.id());
            }
            return binding.follows() == null && KeyConflictContext.IN_GAME.conflicts(other);
        }
    }

    /** A declared binding's mapping. */
    static final class Mapping extends KeyMapping implements BoundKey {
        private Mapping(Binding binding, KeyMapping.Category category) {
            super(binding.nameKey(), context(binding), neoforge(BindingKeys.defaultModifier(binding)),
                BindingKeys.defaultKey(binding), category);
        }

        @Override
        public KeyMapping mapping() {
            return this;
        }

        @Override
        public InputConstants.Key key() {
            return getKey();
        }

        @Override
        public art.arcane.adapt.api.input.KeyModifier modifier() {
            return adapt(getKeyModifier());
        }

        @Override
        public void bind(InputConstants.Key bound, art.arcane.adapt.api.input.KeyModifier held) {
            setKeyModifierAndCode(neoforge(held), bound);
        }

        @Override
        public boolean keepsModifier() {
            return false;
        }
    }
}
