package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Player state the client keeps for itself: draw zoom, the attack charge, effect timers, sprint, swing speed and which
 * hand attacks. Each call reports false for a viewer whose client does not take it, and the caller keeps its server
 * stand-in.
 */
@ApiStatus.Experimental
public interface ClientStatePort {
  ClientStatePort NONE = new ClientStatePort() {
  };

  static ClientStatePort current() {
    return Presentation.port(ClientStatePort.class, Engine.port(ClientStatePort.class, NONE));
  }

  default boolean renders(PlayerRef viewer) {
    return false;
  }

  /**
   * Opens a guard window of {@code ticks} from the next shield raise: the client shows it closing around the crosshair
   * and sends the raise tick so the server can time a perfect guard.
   */
  default boolean guardWindow(PlayerRef player, int ticks) {
    return false;
  }

  /** Sets the attack charge on the client and the server, 0 empty to 1 full. */
  default boolean attackCharge(PlayerRef player, float charge) {
    return false;
  }

  /** Effect timers in the inventory and on the HUD stop counting for {@code ticks}; the server pauses them as well. */
  default boolean freezeEffectTimers(PlayerRef player, int ticks) {
    return false;
  }

  /** The client keeps sprinting while using an item and through a bow release, for {@code ticks}. */
  default boolean keepSprint(PlayerRef player, int ticks) {
    return false;
  }

  /** Arm swings and the attack cooldown run {@code factor} times as fast for {@code ticks}. */
  default boolean swingSpeed(PlayerRef player, double factor, int ticks) {
    return false;
  }

  /** Attacks come from the off hand only, without a main-hand swing, for {@code ticks}. */
  default boolean offhandAttacks(PlayerRef player, int ticks) {
    return false;
  }

  /**
   * World sounds that start on the player's client play at {@code factor} times their pitch for {@code ticks}, such as
   * a slowed-time drift; music and interface sounds stay as they are. A new call replaces the window.
   */
  default boolean soundPitch(PlayerRef player, double factor, int ticks) {
    return false;
  }

  /** The client skips the hurt camera tilt for {@code ticks}. */
  default boolean suppressHurtTilt(PlayerRef player, int ticks) {
    return false;
  }
}
