package art.arcane.adapt.api.mob;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Short mob animation accents built from the mob's own vanilla animations: an arm swing, the iron golem's raised arms,
 * a horse rearing, a crouch, a raised shield. Server owners can turn accents off; then {@link #available()} is false and every play
 * reports false.
 */
@ApiStatus.Experimental
public interface AccentPort {
  AccentPort NONE = new AccentPort() {
  };

  static AccentPort current() {
    return Presentation.port(AccentPort.class, Engine.port(AccentPort.class, NONE));
  }

  default boolean available() {
    return false;
  }

  /** Plays {@code accent} once on {@code entity}; false when its kind has no such animation. */
  default boolean play(EntityRef entity, Accent accent) {
    return false;
  }

  /**
   * The entity eats {@code food}: it holds the food at its mouth and plays the vanilla eating crumbs and sound for a
   * short bite, then lets go. Nothing is consumed. False for players and kinds that cannot hold it.
   */
  default boolean eat(EntityRef entity, ItemRef food) {
    return false;
  }

  /**
   * Plays {@code entity}'s arm swings {@code factor} times as fast on every viewer's client for {@code ticks}, such as
   * a cursed attacker swinging slower; false when nobody draws it.
   */
  default boolean swingSpeed(EntityRef entity, double factor, int ticks) {
    return false;
  }

  /** Vanilla animations an accent can use. */
  enum Accent {
    SWING,
    SWING_OFFHAND,
    ARMS_RAISED,
    OFFER,
    REAR,
    CROUCH,
    SHAKE,
    HURT,
    BLOCK
  }
}
