package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * How many lances deep a kill is. A lance or arrow that kills stamps the corpse with its generation, and a kill of
 * {@link #MAX_GENERATION} fires no follow-up, which ends loops between abilities without a wait of their own.
 */
public final class PairLanceChain {
  /** The generation whose kills fire nothing further. */
  public static final int MAX_GENERATION = 3;
  private static final DataKey<Integer> GENERATION = DataKey.adapt("tragoul_lance_generation", DataCodecs.INT);
  private static final DataKey<String> ORIGIN = DataKey.adapt("tragoul_lance_origin", DataCodecs.STRING);

  private PairLanceChain() {
  }

  /** The generation stamped on {@code corpse}; 0 for a kill no lance or arrow made. */
  public static int generation(LivingRef corpse) {
    Integer generation = corpse.data().get(GENERATION);
    return generation == null ? 0 : generation;
  }

  /** Stamps {@code victim} with {@code generation}; 0 or less clears the stamp. Call on the victim's thread. */
  public static void stamp(LivingRef victim, int generation) {
    stamp(victim, generation, null);
  }

  /** As {@link #stamp(LivingRef, int)}, recording which ability's lance stamped it. */
  public static void stamp(LivingRef victim, int generation, @Nullable Id origin) {
    if (generation <= 0) {
      victim.data().remove(GENERATION);
      victim.data().remove(ORIGIN);
      return;
    }
    victim.data().set(GENERATION, generation);
    if (origin == null) {
      victim.data().remove(ORIGIN);
    } else {
      victim.data().set(ORIGIN, origin.toString());
    }
  }

  /** The ability whose lance stamped {@code corpse}, or null. */
  public static @Nullable Id origin(LivingRef corpse) {
    String raw = corpse.data().get(ORIGIN);
    return raw == null ? null : Id.tryParse(raw);
  }

  /** Whether a kill of {@code corpse} may fire a follow-up lance. */
  public static boolean mayFollowUp(LivingRef corpse) {
    return generation(corpse) < MAX_GENERATION;
  }
}
