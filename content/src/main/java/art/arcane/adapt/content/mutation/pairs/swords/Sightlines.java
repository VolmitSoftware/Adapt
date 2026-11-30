package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Who sees whom in a sword fight: Stealth's detection rules and where an attacker stands against a target's facing. */
final class Sightlines {
  private static final double BEHIND_DOT = -0.25D;

  private Sightlines() {
  }

  /** Stealth's detection rules for {@code observer} looking for {@code player}; false without the Stealth skill. */
  static boolean unseen(PlayerRef player, LivingRef observer) {
    Skill<?> stealth = AdaptApi.content().skill(Id.adapt("stealth")).filter(Skill::isEnabled).orElse(null);
    StealthCore core = stealth == null ? null : StealthCore.of(stealth);
    return core != null && core.unseenBy(player, observer);
  }

  /** Whether {@code attacker} stands behind {@code target}, judged on the ground plane against its facing. */
  static boolean behind(PlayerRef attacker, LivingRef target) {
    Vec3 facing = target.location().direction().withY(0D);
    Vec3 toAttacker = attacker.location().position().subtract(target.location().position()).withY(0D);
    if (facing.lengthSquared() < 1.0E-6D || toAttacker.lengthSquared() < 1.0E-6D) {
      return false;
    }
    return facing.normalize().dot(toAttacker.normalize()) <= BEHIND_DOT;
  }
}
