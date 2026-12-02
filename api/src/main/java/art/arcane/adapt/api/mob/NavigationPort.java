package art.arcane.adapt.api.mob;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.MobRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Path nodes a mob may use beyond its kind's own: climbing ladders and vines, jumping fences and walls. Where
 * {@link #available()} is false the calls report false and content keeps its velocity pushes.
 */
@ApiStatus.Experimental
public interface NavigationPort {
  NavigationPort NONE = new NavigationPort() {
  };

  static NavigationPort current() {
    return Engine.port(NavigationPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /** Lets {@code mob} path up and down climbable blocks. */
  default boolean climbNodes(MobRef mob, boolean on) {
    return false;
  }

  /** Lets {@code mob} path over fences, walls and one-and-a-half block steps by jumping. */
  default boolean jumpNodes(MobRef mob, boolean on) {
    return false;
  }
}
