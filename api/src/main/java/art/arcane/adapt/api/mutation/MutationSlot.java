package art.arcane.adapt.api.mutation;

import org.jetbrains.annotations.ApiStatus;

import java.util.Locale;
import java.util.Objects;

/**
 * One of a mutation's three abilities: the pair and the slot. Signatures are registered per slot.
 *
 * @param pair    the two skills of the mutation, lead first
 * @param ability which of the three abilities this is
 */
@ApiStatus.Experimental
public record MutationSlot(SkillPair pair, AbilitySlot ability) {
  public MutationSlot {
    Objects.requireNonNull(pair, "pair");
    Objects.requireNonNull(ability, "ability");
  }

  /** The key of this ability inside its mutated skill line: the slot name in lower case, such as {@code first}. */
  public String adaptationKey() {
    return ability.name().toLowerCase(Locale.ROOT);
  }

  @Override
  public String toString() {
    return pair.key() + "#" + adaptationKey();
  }
}
