package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/** Sword on-hit effects for a hit that did not come from a melee swing: a thrown blade, an off-hand strike. */
public final class SwordHits {
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final int FIRE_TICKS_PER_LEVEL = 80;

  private SwordHits() {
  }

  /**
   * Runs the attacker's active sword on-hit adaptations once on {@code target} as if {@code sword} struck it:
   * Witherblade, Bloody Blade, Poisoned Blade, then the sword's Fire Aspect; a hit that is not {@code projectile} also
   * runs Hamstring and the Tempest Flow grinds on {@code sword}, which need a blade's contact. Each adaptation keeps its
   * own cooldowns, caps and target checks. Call after the caller's own canDamageTarget check; Fire Aspect has no
   * adaptation of its own to check against. The sword is read, never written.
   */
  public static void applyOnHit(PlayerRef attacker, LivingRef target, ItemRef sword, boolean projectile) {
    Witherblade witherblade = active(attacker, Witherblade.ID, Witherblade.class);
    if (witherblade != null) {
      witherblade.apply(attacker, target);
    }
    SwordsBloodyBlade bloody = active(attacker, SwordsBloodyBlade.ID, SwordsBloodyBlade.class);
    if (bloody != null) {
      bloody.bleed(attacker, target);
    }
    SwordsPoisonedBlade poisoned = active(attacker, SwordsPoisonedBlade.ID, SwordsPoisonedBlade.class);
    if (poisoned != null) {
      poisoned.poison(attacker, target);
    }
    if (!projectile) {
      SwordsHamstring hamstring = active(attacker, SwordsHamstring.ID, SwordsHamstring.class);
      if (hamstring != null) {
        hamstring.hamstring(attacker, target);
      }
      TempestFlow flow = active(attacker, TempestFlow.ID, TempestFlow.class);
      if (flow != null) {
        flow.grind(attacker, target, sword);
      }
    }
    int fire = sword.enchantmentLevel(FIRE_ASPECT);
    if (fire > 0 && !target.isDead()) {
      target.setFireTicks(Math.max(target.fireTicks(), fire * FIRE_TICKS_PER_LEVEL));
    }
  }

  private static <T extends Adaptation<?>> @Nullable T active(PlayerRef player, Id id, Class<T> type) {
    T adaptation = AdaptApi.content().adaptation(id).filter(type::isInstance).map(type::cast).orElse(null);
    return adaptation == null || !adaptation.isEnabled() || adaptation.getActiveLevel(player) <= 0 ? null : adaptation;
  }
}
