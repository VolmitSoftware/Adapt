package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Collection;

/**
 * A name above an entity that only chosen players see; everyone else sees the entity's own name, or none. Where
 * {@link #available()} is false the calls report false.
 */
@ApiStatus.Experimental
public interface NameplatePort {
  NameplatePort NONE = new NameplatePort() {
  };

  static NameplatePort current() {
    return Presentation.port(NameplatePort.class, Engine.port(NameplatePort.class, NONE));
  }

  default boolean available() {
    return false;
  }

  /** Shows {@code text} in Adapt markup above {@code entity} to {@code viewers} for {@code ticks}, 0 until hidden. */
  default boolean show(EntityRef entity, String text, Collection<? extends PlayerRef> viewers, int ticks) {
    return false;
  }

  default void hide(EntityRef entity) {
  }
}
