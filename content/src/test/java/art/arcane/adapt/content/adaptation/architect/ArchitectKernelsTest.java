package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ArchitectKernelsTest {
  private static final Id ELEVATOR = Id.adapt("elevator");
  private static final Id FOUNDATION = Id.adapt("foundation");
  private static final Id STONE = Id.minecraft("stone");
  private static final MotionAbility RIDE = ArchitectKernels.elevatorRide(ELEVATOR, 1.0D, 16);

  @Test
  void jumpOnAnElevatorRidesUpToStandOnTheNextOne() {
    Map<Integer, Id> blocks = KernelBodies.blocks(-1, ELEVATOR, 5, ELEVATOR);
    MotionResult start = RIDE.step(KernelBodies.column(blocks, Vec3.ZERO, true), KernelBodies.pressing(Set.of(VanillaAction.JUMP)),
        MotionState.IDLE, MotionTuning.ofLevel(1));

    assertThat(start.acted()).isTrue();
    assertThat(start.state().phase()).isEqualTo(ArchitectKernels.RIDING);
    assertThat(start.state().memory().y()).isEqualTo(6.0D);
    assertThat(start.velocity().y()).isEqualTo(1.0D);
    assertThat(start.gravityScale()).isZero();
  }

  @Test
  void sneakAscentRidesUpOnlyWithSneakHeld() {
    Map<Integer, Id> blocks = KernelBodies.blocks(-1, ELEVATOR, 5, ELEVATOR);
    MotionTuning tuning = new MotionTuning(1, Map.of("sneakAscent", 1.0D));
    MotionResult plain = RIDE.step(KernelBodies.column(blocks, Vec3.ZERO, true),
        KernelBodies.pressing(Set.of(VanillaAction.JUMP)), MotionState.IDLE, tuning);
    MotionResult sneaking = RIDE.step(KernelBodies.column(blocks, Vec3.ZERO, true),
        KernelBodies.pressing(Set.of(VanillaAction.JUMP, VanillaAction.SNEAK)), MotionState.IDLE, tuning);

    assertThat(plain.acted()).isFalse();
    assertThat(sneaking.acted()).isTrue();
    assertThat(sneaking.velocity().y()).isPositive();
  }

  @Test
  void aRideStopsExactlyAtTheTargetAndCoolsDown() {
    Map<Integer, Id> blocks = KernelBodies.blocks(-1, ELEVATOR);
    MotionState riding = new MotionState(0, 0, ArchitectKernels.RIDING, 4, new Vec3(0.0D, 6.0D, 0.0D));
    MotionResult last = RIDE.step(KernelBodies.column(blocks, Vec3.ZERO, false), KernelBodies.pressing(Set.of()),
        riding, MotionTuning.ofLevel(1));

    assertThat(last.state().phase()).isZero();
    assertThat(last.velocity().y()).isEqualTo(1.0D);
    assertThat(last.state().cooldownTicks()).isPositive();
  }

  @Test
  void aBlockedColumnIsLeftToTheServer() {
    Map<Integer, Id> blocks = KernelBodies.blocks(-1, ELEVATOR, 2, STONE, 5, ELEVATOR);
    MotionResult result = RIDE.step(KernelBodies.column(blocks, Vec3.ZERO, true), KernelBodies.pressing(Set.of(VanillaAction.JUMP)),
        MotionState.IDLE, MotionTuning.ofLevel(1));

    assertThat(result.acted()).isFalse();
  }

  @Test
  void sneakRidesDownOnlyWithRoomAboveTheLowerElevator() {
    Map<Integer, Id> roomy = KernelBodies.blocks(-1, ELEVATOR, -5, ELEVATOR);
    MotionResult down = RIDE.step(KernelBodies.column(roomy, Vec3.ZERO, true), KernelBodies.pressing(Set.of(VanillaAction.SNEAK)),
        MotionState.IDLE, MotionTuning.ofLevel(1));
    Map<Integer, Id> cramped = KernelBodies.blocks(-1, ELEVATOR, -3, ELEVATOR);
    MotionResult none = RIDE.step(KernelBodies.column(cramped, Vec3.ZERO, true), KernelBodies.pressing(Set.of(VanillaAction.SNEAK)),
        MotionState.IDLE, MotionTuning.ofLevel(1));

    assertThat(down.state().memory().y()).isEqualTo(-4.0D);
    assertThat(down.velocity().y()).isEqualTo(-1.0D);
    assertThat(none.acted()).isFalse();
  }

  @Test
  void aRidePassesThroughElevatorsUntilItArrives() {
    Map<Integer, Id> blocks = KernelBodies.blocks(-1, ELEVATOR, -5, ELEVATOR);
    MotionResult down = RIDE.step(KernelBodies.column(blocks, Vec3.ZERO, true),
        KernelBodies.pressing(Set.of(VanillaAction.SNEAK)), MotionState.IDLE, MotionTuning.ofLevel(1));
    MotionResult middle = RIDE.step(KernelBodies.column(blocks, Vec3.ZERO, false), KernelBodies.pressing(Set.of()),
        down.state(), MotionTuning.ofLevel(1));
    MotionState arriving = new MotionState(0, 0, ArchitectKernels.RIDING, 4, new Vec3(0.0D, 6.0D, 0.0D));
    MotionResult last = RIDE.step(KernelBodies.column(blocks, Vec3.ZERO, false), KernelBodies.pressing(Set.of()),
        arriving, MotionTuning.ofLevel(1));

    assertThat(down.noCollideTicks()).isPositive();
    assertThat(middle.noCollideTicks()).isPositive();
    assertThat(last.noCollideTicks()).isZero();
    assertThat(down.sinks()).isTrue();
    assertThat(middle.sinks()).isTrue();
    assertThat(last.sinks()).isFalse();
  }

  @Test
  void nothingHappensOffAnElevator() {
    MotionResult result = RIDE.step(KernelBodies.column(KernelBodies.blocks(-1, STONE, 5, ELEVATOR), Vec3.ZERO, true),
        KernelBodies.pressing(Set.of(VanillaAction.JUMP)), MotionState.IDLE, MotionTuning.ofLevel(1));

    assertThat(result.acted()).isFalse();
  }

  @Test
  void foundationBouncesALandingAfterAFall() {
    MotionAbility bounce = ArchitectKernels.bounceOn(FOUNDATION, 0.4D, 0.8D, 0.75D);
    Map<Integer, Id> blocks = KernelBodies.blocks(-1, FOUNDATION);
    MotionResult falling = bounce.step(KernelBodies.column(blocks, new Vec3(0.0D, -2.0D, 0.0D), false),
        KernelBodies.pressing(Set.of()), MotionState.IDLE, MotionTuning.ofLevel(1));
    MotionResult landed = bounce.step(KernelBodies.column(blocks, new Vec3(0.1D, 0.0D, 0.0D), true),
        KernelBodies.pressing(Set.of()), falling.state(), MotionTuning.ofLevel(1));

    assertThat(falling.acted()).isFalse();
    assertThat(landed.acted()).isTrue();
    assertThat(landed.velocity().y()).isEqualTo(1.5D);
    assertThat(landed.velocity().x()).isEqualTo(0.1D);
  }

  @Test
  void aLandingOnAnythingElseDoesNotBounce() {
    MotionAbility bounce = ArchitectKernels.bounceOn(FOUNDATION, 0.4D, 0.8D, 0.75D);
    MotionState fell = MotionState.IDLE.enter(ArchitectKernels.FALLING, new Vec3(0.0D, -2.0D, 0.0D));
    MotionResult landed = bounce.step(KernelBodies.column(KernelBodies.blocks(-1, STONE), Vec3.ZERO, true),
        KernelBodies.pressing(Set.of()), fell, MotionTuning.ofLevel(1));

    assertThat(landed.acted()).isFalse();
    assertThat(landed.state().phase()).isZero();
  }
}
