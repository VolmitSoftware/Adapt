package art.arcane.adapt.mod.registry.effect;

import art.arcane.adapt.api.declare.CustomEffect;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/** A declared mob effect. It carries no behaviour of its own; Adapt content acts on entities that have it. */
public class AdaptMobEffect extends MobEffect {
    private final CustomEffect.Definition definition;

    public AdaptMobEffect(CustomEffect.Definition definition) {
        super(category(definition), definition.color().packed());
        this.definition = definition;
        EffectModifiers.apply(this, definition);
    }

    public CustomEffect.Definition definition() {
        return definition;
    }

    private static MobEffectCategory category(CustomEffect.Definition definition) {
        return switch (definition.category()) {
            case BENEFICIAL -> MobEffectCategory.BENEFICIAL;
            case HARMFUL -> MobEffectCategory.HARMFUL;
            default -> MobEffectCategory.NEUTRAL;
        };
    }
}
