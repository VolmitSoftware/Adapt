package art.arcane.adapt.api.input;

import org.jetbrains.annotations.ApiStatus;

/** A listener registered with a port; {@link #cancel()} removes it and may be called more than once. */
@ApiStatus.Experimental
@FunctionalInterface
public interface Subscription {
  Subscription NONE = () -> {
  };

  void cancel();
}
