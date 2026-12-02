package art.arcane.adapt.api.input;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Key edges of declared bindings as the server hears them. Where {@link #available()} is false nothing is ever
 * reported and content keeps its server-detected gestures.
 */
@ApiStatus.Experimental
public interface BindingPort {
  BindingPort NONE = new BindingPort() {
  };

  static BindingPort current() {
    return Engine.port(BindingPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /** Whether the player's client last reported the binding as held. */
  default boolean down(PlayerRef player, Binding binding) {
    return false;
  }

  /**
   * Whether the player's client last reported the binding as sharing its vanilla action's key. A binding that never
   * reached the server counts as following when it declares a vanilla action.
   */
  default boolean following(PlayerRef player, Binding binding) {
    return binding.follows() != null;
  }

  default Subscription onKey(Binding binding, KeyListener listener) {
    return Subscription.NONE;
  }
}
