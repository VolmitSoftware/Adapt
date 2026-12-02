package art.arcane.adapt.mod.registry.effect;

import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/** Adds a declared effect's attribute modifiers to its mob effect; an attribute this version lacks is skipped. */
final class EffectModifiers {
    private EffectModifiers() {
    }

    static void apply(MobEffect effect, CustomEffect.Definition definition) {
        int index = 0;
        for (CustomEffect.Modifier modifier : definition.modifiers()) {
            Holder<Attribute> attribute = ModConversions.attribute(modifier.attribute());
            Id key = Id.of(definition.id().namespace(), "effect/" + definition.id().path() + "/" + index++);
            if (attribute != null) {
                effect.addAttributeModifier(attribute, ModConversions.identifier(key), modifier.amount(),
                    switch (modifier.operation()) {
                        case ADD_MULTIPLIED_BASE -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
                        case ADD_MULTIPLIED_TOTAL -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
                        default -> AttributeModifier.Operation.ADD_VALUE;
                    });
            }
        }
    }
}
