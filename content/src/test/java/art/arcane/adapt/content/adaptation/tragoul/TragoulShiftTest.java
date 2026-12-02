package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TragoulShiftTest {
  private final TragoulShift kernel = new TragoulShift();

  @Test
  void shiftPhaseMovesByMemoryOnceThenIdles() {
    Vec3 offset = new Vec3(0D, -2D, 0D);
    MotionResult result = kernel.step(null, null, MotionState.IDLE.enter(TragoulShift.SHIFT, offset),
        MotionTuning.ofLevel(1));
    assertTrue(result.acted());
    assertEquals(offset, result.displacement());
    assertEquals(0, result.state().phase());
    assertTrue(result.noCollideTicks() > 0);
  }

  @Test
  void idleKernelDoesNothing() {
    MotionResult result = kernel.step(null, null, MotionState.IDLE, MotionTuning.ofLevel(1));
    assertFalse(result.acted());
    assertNull(result.displacement());
  }
}
