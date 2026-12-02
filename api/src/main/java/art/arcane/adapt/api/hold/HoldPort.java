package art.arcane.adapt.api.hold;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Optional;
import java.util.function.BiConsumer;

/**
 * Real holds: the target rides an anchor at the holder's hand, or at a fixed point, and cannot act. A holder is a
 * player or a mob such as a golem. Where {@link #available()} is false
 * every begin is empty and content keeps its existing grab code.
 */
@ApiStatus.Experimental
public interface HoldPort {
  HoldPort NONE = new HoldPort() {
  };

  static HoldPort current() {
    return Engine.port(HoldPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /** Empty when the target is too heavy, protected, a boss or already held. */
  default Optional<Hold> begin(EntityRef holder, EntityRef target, HoldSpec spec) {
    return Optional.empty();
  }

  /**
   * Holds the target on an anchor fixed at {@code at}, such as a pit, a web or a block face; the hold has no holder
   * hand and ends by time, by {@link Hold#drop()} or by breaking free.
   */
  default Optional<Hold> beginFixed(EntityRef target, Loc at, HoldSpec spec) {
    return Optional.empty();
  }

  /** Lifts a block without a block entity; empty when protection or hardness refuses. */
  default Optional<Hold> beginBlock(PlayerRef holder, BlockRef block, HoldSpec spec) {
    return Optional.empty();
  }

  default Optional<Hold> of(EntityRef holder) {
    return Optional.empty();
  }

  /** The hold that has this entity. */
  default Optional<Hold> holding(EntityRef target) {
    return Optional.empty();
  }

  /** Runs {@code listener} each time a held entity is carried through another entity. */
  default Subscription onPass(BiConsumer<Hold, EntityRef> listener) {
    return Subscription.NONE;
  }
}
