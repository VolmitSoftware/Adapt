package art.arcane.adapt.api.field;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Positioned cue hosts that survive chunk reloads. Where {@link #available()} is false every place is empty and
 * content keeps its timelines and display entities.
 */
@ApiStatus.Experimental
public interface AnchorPort {
  AnchorPort NONE = new AnchorPort() {
  };

  static AnchorPort current() {
    return Engine.port(AnchorPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  default Optional<Anchor> place(Loc location, AnchorSpec spec) {
    return Optional.empty();
  }

  default Optional<Anchor> find(Id channel, String key) {
    return Optional.empty();
  }

  /** The anchors of {@code channel} loaded right now. */
  default List<Anchor> find(Id channel) {
    return List.of();
  }

  /**
   * Runs {@code listener} each time a persistent anchor of {@code channel} comes back with its chunk, after a restart
   * or a chunk unload.
   */
  default Subscription onLoad(Id channel, Consumer<Anchor> listener) {
    return Subscription.NONE;
  }

  default void removeAll(Id channel) {
  }
}
