package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * What a brew turns bottles into: the registered potion where declared content is registered, the coloured vanilla
 * potion with custom effects elsewhere.
 */
public final class BrewResults {
  private BrewResults() {
  }

  public static ItemRef result(Id registered, Supplier<ItemRef> vanilla) {
    return BrewingDeclarations.registered() ? Potions.vanilla(Potions.Type.REGULAR, registered) : vanilla.get();
  }

  /** The effects a bottle gives: its custom effects plus those of a registered brew it is based on that no custom one replaces. */
  public static List<EffectInstance> effects(PotionContents contents) {
    List<EffectInstance> effects = new ArrayList<>(contents.customEffects());
    for (EffectInstance base : BrewingDeclarations.effectsOf(contents.potion())) {
      if (effects.stream().noneMatch((EffectInstance custom) -> custom.type().equals(base.type()))) {
        effects.add(base);
      }
    }
    return effects;
  }

  public static List<EffectInstance> effects(ItemRef item) {
    Optional<PotionContents> contents = item == null ? Optional.empty() : item.potionContents();
    return contents.map(BrewResults::effects).orElse(List.of());
  }
}
