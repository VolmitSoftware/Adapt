package art.arcane.adapt.content.mutation.pairs;

/** Sets a pair ability's configured cooldown from tests in other packages. */
public final class PairCooldowns {
  private PairCooldowns() {
  }

  /** Gives {@code ability} a cooldown of {@code millis} at every level. */
  public static void set(PairAbility<?> ability, long millis) {
    ability.getConfig().cooldownMillisByLevel = new long[]{millis, millis, millis};
  }
}
