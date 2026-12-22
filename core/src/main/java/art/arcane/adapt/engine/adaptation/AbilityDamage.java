package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Damage an ability deals in a player's name. The server reports it as that player's attack, so while it lands
 * {@link AdaptationRuntimeGuards#resolveAttackContext} refuses it and no upgrade reads it as a melee hit. The same goes
 * for a melee hit an ability fixed, for the rest of its dispatch.
 */
public final class AbilityDamage {
  private static final ThreadLocal<int[]> DEPTH = ThreadLocal.withInitial(() -> new int[1]);
  /** Dispatch id of the last hit an ability fixed on this thread; 0 is never a dispatch id. */
  private static final ThreadLocal<long[]> FIXED = ThreadLocal.withInitial(() -> new long[1]);

  private AbilityDamage() {
  }

  /**
   * Lands in full even inside the hurt cooldown a hit just opened, where the server would drop it or keep only what it
   * has above that hit. The cooldown is put back as it was, so the next hit is weighed against the hit before the
   * strike, never against the strike.
   */
  public static void deal(LivingRef target, double amount, EntityRef source) {
    land(target, () -> target.damage(amount, source));
  }

  /** {@link #deal} as the vanilla damage type {@code damageType}; an unknown type lands as plain damage. */
  public static void dealAs(LivingRef target, double amount, Id damageType, EntityRef source) {
    land(target, () -> target.damage(amount, damageType, source));
  }

  /** Takes the hurt cooldown like any other hit, for a strike that repeats on one target. */
  public static void repeat(LivingRef target, double amount, EntityRef source) {
    int[] depth = DEPTH.get();
    depth[0]++;
    try {
      target.damage(amount, source);
    } finally {
      depth[0]--;
    }
  }

  /** Marks the hit with {@code dispatchId} as fixed; every priority of one hit runs on the same thread. */
  public static void fix(long dispatchId) {
    FIXED.get()[0] = dispatchId;
  }

  public static boolean fixed(long dispatchId) {
    return FIXED.get()[0] == dispatchId;
  }

  public static boolean dealing() {
    return DEPTH.get()[0] > 0;
  }

  private static void land(LivingRef target, Runnable damage) {
    int[] depth = DEPTH.get();
    depth[0]++;
    int ticks = target.noDamageTicks();
    double lastHurt = target.lastHurtAmount();
    try {
      target.setNoDamageTicks(0);
      damage.run();
    } finally {
      target.setNoDamageTicks(ticks);
      target.setLastHurtAmount(lastHurt);
      depth[0]--;
    }
  }
}
