package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.content.minion.ServantPack;

/**
 * How long one servant lasts and what lifetime it traded for damage. Granted time past the ceiling is not added: each
 * 10 seconds of it becomes {@code bonusPerTenSeconds} extra damage.
 *
 * @param ticks       ticks until the servant crumbles; unused when permanent
 * @param permanent   true when the servant has no expiry
 * @param damageBonus fraction added to the servant's damage, 0.06 being 6% more
 */
record ServantLifetime(int ticks, boolean permanent, double damageBonus) {
  private static final double TICKS_PER_TEN_SECONDS = 200D;
  private static final int MINIMUM_CEILING_TICKS = 20;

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
