package art.arcane.adapt.api.world;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

/**
 * Changes the level the game reads for an enchantment on a stack without rewriting the stack. Where
 * {@link #available()} is false no hook runs and content keeps writing levels.
 */
@ApiStatus.Experimental
public interface EnchantLevelPort {
  EnchantLevelPort NONE = new EnchantLevelPort() {
  };

  static EnchantLevelPort current() {
    return Engine.port(EnchantLevelPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  default Subscription onLevel(LevelHook hook) {
    return Subscription.NONE;
  }

  @FunctionalInterface
  interface LevelHook {
    /** The level to use; return {@code level} to leave it. */
    int level(ItemRef item, Id enchantment, int level);
  }
}
