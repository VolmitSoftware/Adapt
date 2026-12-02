package art.arcane.adapt.api.motion;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/** The keys and look of one tick, with press and release edges. Directions are in the body's local frame. */
@ApiStatus.Experimental
public interface MotionInput {
  boolean down(VanillaAction action);

  boolean pressed(VanillaAction action);

  boolean released(VanillaAction action);

  /** The state of a declared binding, by its id. */
  boolean down(Id binding);

  boolean pressed(Id binding);

  boolean released(Id binding);

  /**
   * Whether the binding still shares its vanilla action's key, so a kernel keeps that action's gesture layering;
   * false once the player gave it a key of its own.
   */
  default boolean following(Id binding) {
    return true;
  }

  /** Forward input from -1 to 1. */
  float forward();

  /** Strafe input from -1 (right) to 1 (left). */
  float strafe();

  Vec3 look();

  /** The client tick this input belongs to. */
  long tick();
}
