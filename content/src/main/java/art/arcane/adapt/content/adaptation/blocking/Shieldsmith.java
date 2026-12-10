package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Tempered Guard, Shieldbearer's Resolve and Bulwark Bash: a bash ends the shield's cooldown and grants
 * Resistance.
 */
public final class Shieldsmith {
  public static final Id ID = Id.adapt("blocking/shieldsmith");
  public static final List<Id> MEMBERS = List.of(BlockingTemperedGuard.ID, BlockingShieldbearersResolve.ID, BlockingBulwarkBash.ID);
  private static final Id RESISTANCE = Id.minecraft("resistance");

  private Shieldsmith() {
  }

  /** Whether {@code p} can bash while the shield is on cooldown, which the bash then ends. */
  static boolean bashesThrough(BlockingBulwarkBash bash, PlayerRef p) {
    return bash.mastery(p, ID);
  }

  /** After a landed bash: ends the shield's cooldown and gives Resistance. */
  static void steel(BlockingBulwarkBash bash, PlayerRef p) {
    if (!bash.mastery(p, ID)) {
      return;
    }
    p.setCooldown(BlockingShields.SHIELD, 0);
    p.addEffect(EffectInstance.of(RESISTANCE, Math.max(0, bash.getConfig().masteryShieldsmithResistanceTicks), 0));
  }
}
