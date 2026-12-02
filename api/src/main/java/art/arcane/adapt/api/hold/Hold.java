package art.arcane.adapt.api.hold;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.util.Optional;

/** One creature or block held at a holder's hand or at a fixed point. */
@ApiStatus.Experimental
public interface Hold {
  /** The player or mob holding; for a fixed hold, the anchor entity. */
  EntityRef holder();

  /** Where a fixed hold is anchored; empty for a hold at a hand. */
  default Optional<Loc> fixedAt() {
    return Optional.empty();
  }

  /** The held creature; empty for a held block. */
  Optional<EntityRef> target();

  boolean isBlock();

  /** Mass from bounding box volume and maximum health; it sets hold time, holder slow and throw force. */
  double mass();

  int heldTicks();

  boolean active();

  /** Lets go with this velocity; what was held becomes a thrown thing with contact damage. */
  void release(Vec3 throwVelocity);

  void drop();
}
