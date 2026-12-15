package art.arcane.adapt.content.adaptation;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;

/** Ongoing damage after the initial impact, on the target's thread. */
public final class PeriodicDamage {
  private PeriodicDamage() {
  }

  public static void repeat(LivingRef target, double amount, PlayerRef source) {
    pulse(target, () -> AbilityDamage.repeat(target, amount, source));
  }

  /**
   * Vanilla applies damage above the previous hit during the first half of its cooldown without starting
   * another hurt animation. For a fresh pulse, open that same window with a zero previous hit. This keeps
   * armor, absorption, cancellable damage events, kill credit, totems and the normal spacing of bleeds.
   */
  public static void pulse(LivingRef target, Runnable damage) {
    if (!(target instanceof PlayerRef player)) {
      damage.run();
      return;
    }
    double before = player.health();
    int ticks = player.noDamageTicks();
    int duration = player.maxNoDamageTicks();
    if (ticks > duration / 2) {
      damage.run();
    } else {
      double previous = player.lastHurtAmount();
      player.setNoDamageTicks(Math.max(1, duration));
      try {
        player.setLastHurtAmount(0D);
        damage.run();
      } finally {
        // A cancelled or replaced pulse must leave the previous hit and its cooldown alone.
        if (player.lastHurtAmount() == 0D) {
          player.setNoDamageTicks(ticks);
          player.setLastHurtAmount(previous);
        } else if (duration <= 0) {
          player.setNoDamageTicks(0);
        }
      }
    }
    double after = player.health();
    if (after > 0D && after < before) {
      player.syncHealthMetadata();
    }
  }
}
