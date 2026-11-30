package art.arcane.adapt.api.mutation;

import org.jetbrains.annotations.ApiStatus;

/**
 * The three ability slots of a mutation. Each holds one hand-made {@link Signature} of
 * {@link MutationPrice#ABILITY}'s three levels; a slot no addon registered a signature for is not offered.
 */
@ApiStatus.Experimental
public enum AbilitySlot {
  FIRST,
  SECOND,
  THIRD
}
