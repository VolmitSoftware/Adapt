package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.content.minion.ServantPack;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.MobRef;

/**
 * How long one servant lasts and what lifetime it traded for damage. Granted time past the ceiling is not added: each
 * 10 seconds of it becomes {@code bonusPerTenSeconds} extra damage.
 *
 * @param ticks       ticks until the servant crumbles; unused when permanent
 * @param permanent   true when the servant has no expiry
 * @param damageBonus fraction added to the servant's damage, 0.06 being 6% more
 */
public record ServantLifetime(int ticks, boolean permanent, double damageBonus) {
  private static final double TICKS_PER_TEN_SECONDS = 200D;
  private static final int MINIMUM_CEILING_TICKS = 20;
  private static final DataKey<Long> HOLD_UNTIL = DataKey.adapt("tragoul_servant_hold_until", DataCodecs.LONG);
  private static final DataKey<Long> HELD_AT = DataKey.adapt("tragoul_servant_held_at", DataCodecs.LONG);

  /**
   * Pauses the servant's countdown until {@code untilMillis}, {@link Long#MAX_VALUE} for no expiry; the time it had
   * left when the hold began runs again afterwards. A later hold moves the end of the current one.
   */
  public static void hold(MobRef servant, long untilMillis) {
    if (!servant.data().has(HELD_AT)) {
      servant.data().set(HELD_AT, System.currentTimeMillis());
    }
    servant.data().set(HOLD_UNTIL, untilMillis);
  }

  /** True while a hold set by {@link #hold} is pausing the servant. */
  static boolean held(MobRef servant) {
    return servant.data().has(HOLD_UNTIL);
  }

  /**
   * The expiry of a servant that would expire at {@code expiresAt} without its hold: the hold's end plus the time it
   * had left when the hold began. A hold that ended by {@code now} is cleared.
   */
  static long settle(MobRef servant, long expiresAt, long now) {
    Long until = servant.data().get(HOLD_UNTIL);
    Long heldAt = servant.data().get(HELD_AT);
    if (until == null || heldAt == null || expiresAt == ServantPack.NEVER_EXPIRES) {
      return expiresAt;
    }
    if (until == Long.MAX_VALUE) {
      return ServantPack.NEVER_EXPIRES;
    }
    long remaining = Math.max(0L, expiresAt - heldAt);
    long resumed = until > Long.MAX_VALUE - remaining ? ServantPack.NEVER_EXPIRES : until + remaining;
    if (until <= now) {
      servant.data().remove(HOLD_UNTIL);
      servant.data().remove(HELD_AT);
    }
    return resumed;
  }

  static ServantLifetime of(int grantedTicks, boolean permanent, int ceilingTicks, double bonusPerTenSeconds) {
    int ceiling = Math.max(MINIMUM_CEILING_TICKS, ceilingTicks);
    int granted = Math.max(0, grantedTicks);
    int extra = Math.max(0, granted - ceiling);
    double bonus = Double.isFinite(bonusPerTenSeconds) && bonusPerTenSeconds > 0D
        ? (extra / TICKS_PER_TEN_SECONDS) * bonusPerTenSeconds : 0D;
    return new ServantLifetime(Math.min(granted, ceiling), permanent, bonus);
  }

  /** The wall-clock moment the servant expires, or {@link ServantPack#NEVER_EXPIRES}. */
  long expiresAt(long nowMillis) {
    return permanent ? ServantPack.NEVER_EXPIRES : nowMillis + (ticks * 50L);
  }
}
