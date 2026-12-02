package art.arcane.adapt.api.motion;

import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * What a kernel carries from tick to tick: charges and cooldown, which the server owns and syncs, and a phase with
 * its age and one remembered vector, which the kernel owns. {@code phase} 0 is idle.
 */
@ApiStatus.Experimental
public record MotionState(int charges, int cooldownTicks, int phase, int phaseTicks, Vec3 memory) {
  public static final MotionState IDLE = new MotionState(0, 0, 0, 0, Vec3.ZERO);

  public MotionState {
    Objects.requireNonNull(memory, "memory");
  }

  public MotionState withCharges(int value) {
    return new MotionState(value, cooldownTicks, phase, phaseTicks, memory);
  }

  public MotionState withCooldown(int ticks) {
    return new MotionState(charges, ticks, phase, phaseTicks, memory);
  }

  public MotionState enter(int newPhase, Vec3 newMemory) {
    return new MotionState(charges, cooldownTicks, newPhase, 0, newMemory);
  }

  /** One tick later: the phase a tick older and the cooldown a tick shorter. */
  public MotionState aged() {
    return new MotionState(charges, Math.max(0, cooldownTicks - 1), phase, phase == 0 ? 0 : phaseTicks + 1, memory);
  }
}
