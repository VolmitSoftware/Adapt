package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** The Mastery of Poisoned Blade, Bloody Blade and Hamstring: Hamstring also slows a target that is poisoned and bleeding. */
public final class VenomedEdge {
  public static final Id ID = Id.adapt("swords/venomed_edge");
  public static final List<Id> MEMBERS = List.of(SwordsPoisonedBlade.ID, SwordsBloodyBlade.ID, SwordsHamstring.ID);
  private static final Id POISON = Id.minecraft("poison");

  private VenomedEdge() {
  }

  /** Whether the attacker's Hamstring slows {@code target} without it fleeing. */
  static boolean slows(SwordsHamstring hamstring, PlayerRef attacker, LivingRef target) {
    return hamstring.mastery(attacker, ID) && target.hasEffect(POISON)
        && AdaptApi.content().adaptation(SwordsBloodyBlade.ID).orElse(null) instanceof SwordsBloodyBlade blade
        && blade.bleeding(target);
  }
}
