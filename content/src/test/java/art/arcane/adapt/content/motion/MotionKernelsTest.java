package art.arcane.adapt.content.motion;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.content.adaptation.KernelFixture;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MotionKernelsTest {
  private static final Id DIVE = Id.adapt("test/dive");
  private static final MotionTuning NONE = MotionTuning.ofLevel(1);
  private static final MotionState ARMED = MotionState.IDLE.withCharges(1);

  @Test
  void burrowHoldsSpeedWithNoGravityAlongTheClampedLook() {
    MotionAbility burrow = MotionKernels.burrow(new MotionKernels.BurrowSpec(DIVE, 6.0D, 45.0D, 40));
    KernelFixture.Body body = new KernelFixture.Body();
    KernelFixture.Input input = new KernelFixture.Input();
    input.look = new Vec3(0.0D, -1.0D, 1.0D).normalize().add(0.0D, -0.5D, 0.0D);
    input.bindingsPressed.add(DIVE);

    MotionResult start = burrow.step(body, input, ARMED, NONE);
    input.bindingsPressed.clear();
    MotionResult held = burrow.step(body, input, start.state(), NONE);

    for (MotionResult result : List.of(start, held)) {
      assertThat(result.acted()).isTrue();
      assertThat(result.gravityScale()).isZero();
      assertThat(result.velocity().length()).isCloseTo(0.3D, within());
      assertThat(Math.toDegrees(Math.asin(-result.velocity().y() / result.velocity().length())))
          .isCloseTo(45.0D, within());
    }
    assertThat(start.chargeSpend()).isEqualTo(1);
    assertThat(held.chargeSpend()).isZero();
    assertThat(held.state().phase()).isEqualTo(MotionKernels.ACTIVE);
  }

  @Test
  void burrowWaitsAtAClosedCellAndEndsOnASecondPressOrTheLengthCap() {
    MotionAbility burrow = MotionKernels.burrow(new MotionKernels.BurrowSpec(DIVE, 5.0D, 30.0D, 3));
    KernelFixture.Body body = new KernelFixture.Body();
    KernelFixture.Input input = new KernelFixture.Input();
    input.bindingsPressed.add(DIVE);
    MotionState running = burrow.step(body, input, ARMED, NONE).state();
    input.bindingsPressed.clear();

    body.solid = (Vec3 offset) -> true;
    MotionResult blocked = burrow.step(body, input, running, NONE);
    assertThat(blocked.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(blocked.state().phase()).isEqualTo(MotionKernels.ACTIVE);

    input.bindingsPressed.add(DIVE);
    assertThat(burrow.step(body, input, running, NONE).state().phase()).isEqualTo(MotionKernels.IDLE);

    input.bindingsPressed.clear();
    MotionState state = running;
    for (int tick = 0; tick < 3; tick++) {
      state = burrow.step(body, input, state, NONE).state();
    }
    assertThat(state.phase()).isEqualTo(MotionKernels.IDLE);
  }

  @Test
  void burrowNeedsACharge() {
    MotionAbility burrow = MotionKernels.burrow(new MotionKernels.BurrowSpec(DIVE, 5.0D, 30.0D, 20));
    KernelFixture.Input input = new KernelFixture.Input();
    input.bindingsPressed.add(DIVE);
    assertThat(burrow.step(new KernelFixture.Body(), input, MotionState.IDLE, NONE).acted()).isFalse();
    assertThatThrownBy(() -> new MotionKernels.BurrowSpec(DIVE, 0.0D, 30.0D, 20))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void wallRunCapsTangentSpeedAndKeepsLowGravity() {
    WallBody body = new WallBody();
    body.velocity = new Vec3(0.7D, 0.1D, 0.2D);
    KernelFixture.Input input = new KernelFixture.Input();

    MotionResult start = MotionKernels.WALL_RUN.step(body, input, ARMED, NONE);
    assertThat(start.acted()).isTrue();
    assertThat(start.chargeSpend()).isEqualTo(1);
    assertThat(start.gravityScale()).isEqualTo(0.25D);
    assertThat(start.velocity().z()).isZero();
    assertThat(start.velocity().x()).isCloseTo(0.7D, within());

    MotionState state = start.state();
    MotionResult last = start;
    for (int tick = 0; tick < 29; tick++) {
      body.velocity = last.velocity().multiply(0.91D);
      last = MotionKernels.WALL_RUN.step(body, input, state, NONE);
      state = last.state();
    }
    assertThat(last.state().phase()).isEqualTo(MotionKernels.ACTIVE);
    assertThat(last.velocity().withY(0.0D).length()).isCloseTo(MotionKernels.WALL_RUN_CAP, within());

    input.pressed.add(VanillaAction.JUMP);
    MotionResult kick = MotionKernels.WALL_RUN.step(body, input, state, NONE);
    assertThat(kick.state().phase()).isEqualTo(MotionKernels.IDLE);
    assertThat(kick.velocity().withY(0.0D).length()).isCloseTo(MotionKernels.WALL_RUN_CAP, within());
    assertThat(kick.velocity().z()).isLessThan(0.0D);
  }

  @Test
  void wallRunRefusesSlowSneakingGlassAndGround() {
    KernelFixture.Input input = new KernelFixture.Input();
    WallBody slow = new WallBody();
    slow.velocity = new Vec3(0.1D, 0.0D, 0.0D);
    assertThat(MotionKernels.WALL_RUN.step(slow, input, ARMED, NONE).acted()).isFalse();

    WallBody glass = new WallBody();
    glass.wall = Id.minecraft("white_stained_glass");
    assertThat(MotionKernels.WALL_RUN.step(glass, input, ARMED, NONE).acted()).isFalse();

    WallBody grounded = new WallBody();
    grounded.onGround = true;
    assertThat(MotionKernels.WALL_RUN.step(grounded, input, ARMED, NONE).acted()).isFalse();

    input.down.add(VanillaAction.SNEAK);
    assertThat(MotionKernels.WALL_RUN.step(new WallBody(), input, ARMED, NONE).acted()).isFalse();
    assertThat(MotionKernels.WALL_RUN.step(new WallBody(), new KernelFixture.Input(), MotionState.IDLE, NONE)
        .acted()).isFalse();
  }

  @Test
  void useStrideNeverActsAndScalesOnlyWhenArmed() {
    MotionTuning half = new MotionTuning(2, Map.of("share", 0.5D));
    MotionTuning full = new MotionTuning(3, Map.of("share", 1.5D, "sprint", 1.0D));
    KernelFixture.Input input = new KernelFixture.Input();
    input.down.add(VanillaAction.USE);

    assertThat(MotionKernels.USE_STRIDE.step(new KernelFixture.Body(), input, ARMED, full).acted()).isFalse();
    assertThat(MotionKernels.ATTACK_SPRINT.step(new KernelFixture.Body(), input, ARMED, full).acted()).isFalse();
    assertThat(MotionKernels.strideMultiplier(0.2F, ARMED, half)).isEqualTo(0.5F);
    assertThat(MotionKernels.strideMultiplier(0.2F, ARMED, full)).isEqualTo(1.0F);
    assertThat(MotionKernels.strideMultiplier(0.2F, MotionState.IDLE, full)).isEqualTo(0.2F);
    assertThat(MotionKernels.strideMultiplier(0.8F, ARMED, half)).isEqualTo(0.8F);
    assertThat(MotionKernels.strideKeepsSprint(ARMED, full)).isTrue();
    assertThat(MotionKernels.strideKeepsSprint(ARMED, half)).isFalse();
    assertThat(MotionKernels.strideKeepsSprint(MotionState.IDLE, full)).isFalse();
  }

  @Test
  void attackSprintKeepsOnlyWhileArmed() {
    assertThat(MotionKernels.attackSprintArmed(ARMED)).isTrue();
    assertThat(MotionKernels.attackSprintArmed(MotionState.IDLE)).isFalse();
  }

  @Test
  void clientMixinsAreListedOnEveryTargetButTheOldest() throws IOException {
    Path sources = modCommonSources();
    for (String overlay : List.of("main", "families/mapped", "versions/26.1.2", "versions/26.2")) {
      String config = Files.readString(sources.resolve(overlay).resolve("resources/adapt.mixins.json"));
      assertThat(config).as(overlay)
          .contains("\"fidelity.client.LocalPlayerUseSlowdown\"", "\"fidelity.client.ClientPlayerAttackSprint\"");
    }
    String oldest = Files.readString(sources.resolve("versions/1.20.1/resources/adapt.mixins.json"));
    assertThat(oldest).doesNotContain("LocalPlayerUseSlowdown", "ClientPlayerAttackSprint");
  }

  private static Path modCommonSources() {
    Path directory = Path.of("").toAbsolutePath();
    while (directory != null && !Files.isDirectory(directory.resolve("adapters/mod-common/src"))) {
      directory = directory.getParent();
    }
    assertThat(directory).as("repository root").isNotNull();
    return directory.resolve("adapters/mod-common/src");
  }

  private static org.assertj.core.data.Offset<Double> within() {
    return org.assertj.core.data.Offset.offset(1.0E-6D);
  }

  /** An airborne body with a wall on its +Z side, moving along +X. */
  private static final class WallBody implements MotionBody {
    private boolean onGround;
    private Vec3 velocity = new Vec3(0.4D, 0.0D, 0.1D);
    private Id wall = Id.minecraft("stone");

    @Override
    public Vec3 position() {
      return Vec3.ZERO;
    }

    @Override
    public Vec3 velocity() {
      return velocity;
    }

    @Override
    public boolean onGround() {
      return onGround;
    }

    @Override
    public boolean sprinting() {
      return true;
    }

    @Override
    public Fluid fluid() {
      return Fluid.NONE;
    }

    @Override
    public Pose pose() {
      return Pose.STANDING;
    }

    @Override
    public double width() {
      return 0.6D;
    }

    @Override
    public double height() {
      return 1.8D;
    }

    @Override
    public Orientation orientation() {
      return Orientation.WORLD;
    }

    @Override
    public Optional<WallContact> wallContact(double reach) {
      return Optional.of(new WallContact(new Vec3(0.0D, 0.0D, -1.0D), 0.1D));
    }

    @Override
    public Id blockAt(double dx, double dy, double dz) {
      return dz > 0.3D ? wall : Id.minecraft("air");
    }

    @Override
    public boolean collides(double dx, double dy, double dz) {
      return false;
    }

    @Override
    public double ledgeBelow(double maxDrop) {
      return -1.0D;
    }
  }
}
