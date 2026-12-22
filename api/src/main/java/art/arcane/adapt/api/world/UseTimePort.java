package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Item use speed on the client and the server together: bow and crossbow draw, eating, drinking, blocking raise and
 * spyglass. Where {@link #available()} is false the calls report false and content keeps its own timers.
 */
@ApiStatus.Experimental
public interface UseTimePort {
  UseTimePort NONE = new UseTimePort() {
  };

  static UseTimePort current() {
    return Engine.port(UseTimePort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /**
   * Uses {@code item} (any item when null) {@code factor} times as fast for {@code ticks}; above 1 is faster. A later
   * call for the same item replaces it.
   */
  default boolean scale(PlayerRef player, @Nullable Id item, double factor, int ticks) {
    return false;
  }

  /** The factor the player uses {@code item} at now; 1 when none applies. */
  default double factor(PlayerRef player, Id item) {
    return 1.0D;
  }

  default void clear(PlayerRef player) {
  }

  /**
   * Sets how many ticks are left on the item the player is using now (1 finishes it next tick). Works without
   * {@link #available()}. False when nothing is in use or the platform cannot set it (Spigot).
   */
  default boolean setUseRemaining(PlayerRef player, int ticks) {
    return false;
  }

  /**
   * Writes the 26.x use_effects component on {@code item}: the move speed multiplier while it is in use and whether
   * the player may sprint. The stamp must never be saved: the caller strips it with {@link #clearUseEffects} on finish,
   * cancel, slot change, drop, death, quit and disable. False before 26.x and on Spigot.
   */
  default boolean stampUseEffects(ItemRef item, double speedMultiplier, boolean canSprint) {
    return false;
  }

  /** Removes a use_effects stamp from {@code item}, giving it the item type's own value back. */
  default void clearUseEffects(ItemRef item) {
  }
}
