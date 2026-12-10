package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

/**
 * Static render layers on vanilla mobs and players. Where {@link #available()} is false the calls report false and
 * content keeps its particles and equipment tricks.
 */
@ApiStatus.Experimental
public interface LayerPort {
  LayerPort NONE = new LayerPort() {
  };

  static LayerPort current() {
    return Presentation.port(LayerPort.class, Engine.port(LayerPort.class, NONE));
  }

  default boolean available() {
    return false;
  }

  /** Shows the layer on the entity, replacing the same layer id. */
  default boolean show(EntityRef entity, LayerSpec spec) {
    return false;
  }

  default boolean showing(EntityRef entity, Id layer) {
    return false;
  }

  default void hide(EntityRef entity, Id layer) {
  }

  default void hideAll(EntityRef entity) {
  }
}
