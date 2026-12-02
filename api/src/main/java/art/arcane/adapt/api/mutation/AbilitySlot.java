package art.arcane.adapt.api.mutation;

import org.jetbrains.annotations.ApiStatus;

/**
 * The three ability slots of a mutation. Each holds one hand-made {@link Signature}, priced at its
 * {@link Signature#price()}; a slot no addon registered a signature for is not offered.
 */
@ApiStatus.Experimental
public enum AbilitySlot {
  FIRST,
  SECOND,
  THIRD
}
