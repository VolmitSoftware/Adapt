package art.arcane.adapt.api.field;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

import java.util.Optional;

/**
 * Area entities with a dome or volume renderer and enter and leave hooks. Where {@link #available()} is false every
 * open is empty and content keeps its particle rings and radius scans.
 */
@ApiStatus.Experimental
public interface FieldPort {
  FieldPort NONE = new FieldPort() {
  };

  static FieldPort current() {
    return Engine.port(FieldPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  default Optional<Field> open(Loc center, FieldSpec spec) {
    return Optional.empty();
  }

  /** A field that follows {@code entity}. */
  default Optional<Field> attach(EntityRef entity, FieldSpec spec) {
    return Optional.empty();
  }
}
