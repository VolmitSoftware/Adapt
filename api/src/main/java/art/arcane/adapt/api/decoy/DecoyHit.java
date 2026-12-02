package art.arcane.adapt.api.decoy;

import art.arcane.adapt.platform.entity.EntityRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/** A hit on a decoy; {@code broken} is true when it was the last hit the decoy takes. */
@ApiStatus.Experimental
public record DecoyHit(Decoy decoy, @Nullable EntityRef attacker, double damage, boolean broken) {
  public DecoyHit {
    Objects.requireNonNull(decoy, "decoy");
  }
}
