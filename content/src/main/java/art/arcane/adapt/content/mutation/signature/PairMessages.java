package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.mutation.MutationSlot;

/**
 * The message keys of the abilities Adapt ships: each ability's name, description and stat labels, under
 * {@code adapt.mutated.signature.<lead>.<partner>.<slot>}.
 */
public final class PairMessages {
  private PairMessages() {
  }

  /** The localization key of a built-in ability: {@code adapt.mutated.signature.<lead>.<partner>.<slot>}. */
  public static String signatureKey(MutationSlot slot) {
    return "adapt.mutated.signature." + slot.pair().lead().path() + "." + slot.pair().partner().path() + "."
        + slot.adaptationKey();
  }
}
