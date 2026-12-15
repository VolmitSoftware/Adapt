package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;

/** A short bleed in the way Bloody Blade bleeds: a small hit every half second for a while, in the attacker's name. */
final class Bleeds {
  private static final int TICKS_PER_PROC = 10;

  private Bleeds() {
  }

  /** Bleeds {@code target} for {@code millis}, {@code perProc} damage each half second, credited to {@code attacker}. */
  static void start(Adaptation<?> owner, PlayerRef attacker, LivingRef target, long millis, double perProc) {
    int procs = (int) Math.max(1L, millis / (TICKS_PER_PROC * 50L));
    boolean shown = SwordsBloodyBlade.applyBleed(target, procs * TICKS_PER_PROC, 0);
    for (int proc = 1; proc <= procs; proc++) {
      AdaptApi.scheduler().runEntity(target, () -> {
        if (target.isValid() && !target.isDead() && attacker.isOnline()) {
          PeriodicDamage.repeat(target, perProc, attacker);
          if (shown) {
            return;
          }
          Fx.now(owner, target.location().add(0D, target.height() * 0.6D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, attacker)
              .particle(Particles.DAMAGE_INDICATOR, 2, 0, 0, 0, 0.1D, 0.05D);
        }
      }, proc * TICKS_PER_PROC);
    }
  }
}
