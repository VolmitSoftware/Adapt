package art.arcane.adapt.api.decoy;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;
import java.util.Optional;

/**
 * Decoys: a registered stand-in with its owner's skin that mobs target. Where {@link #available()} is false every
 * spawn is empty and content keeps its armor stands and invisibility tricks.
 */
@ApiStatus.Experimental
public interface DecoyPort {
  DecoyPort NONE = new DecoyPort() {
  };

  static DecoyPort current() {
    return Engine.port(DecoyPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  default Optional<Decoy> spawn(PlayerRef owner, Loc at, DecoySpec spec) {
    return Optional.empty();
  }

  /** The decoy this entity is. */
  default Optional<Decoy> of(EntityRef entity) {
    return Optional.empty();
  }

  default List<Decoy> owned(PlayerRef owner) {
    return List.of();
  }
}
