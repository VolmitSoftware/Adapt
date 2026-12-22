package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SeaborneKernelsTest {
  private static final Id BINDING = Id.adapt("seaborne/hydro_jet");
  private static final Id CUE = Id.adapt("seaborne/jet");
  private static final Id LAVA_CUE = Id.adapt("seaborne/lava_jet");
  private static final MotionAbility JET = SeaborneKernels.hydroJet(BINDING, CUE, LAVA_CUE);
  private static final MotionTuning TUNING = new MotionTuning(3, Map.of("speed", 1.5D, "ticks", 4D, "steer", 0.5D,
      "cooldown", 2D));
  private static final MotionState READY = new MotionState(2, 0, 0, 0, Vec3.ZERO);

  @Test
  void hydroJetStartsOnPressWhileSwimmingAndSpendsACharge() {
    MotionResult result = JET.step(body(MotionBody.Fluid.WATER, Pose.SWIMMING), input(true, new Vec3(1, 0, 0)), READY,
        TUNING);

    assertThat(result.acted()).isTrue();
    assertThat(result.chargeSpend()).isEqualTo(1);
    assertThat(result.velocity().x()).isCloseTo(1.5D, within(1.0E-9));
    assertThat(result.gravityScale()).isZero();
    assertThat(result.holdPose()).isEqualTo(Pose.SWIMMING);
    assertThat(result.cue().id()).isEqualTo(CUE);
    assertThat(result.state().phase()).isEqualTo(SeaborneKernels.JETTING);
  }

  @Test
  void hydroJetInLavaSendsTheLavaCue() {
    MotionTuning lava = new MotionTuning(3, Map.of("speed", 1.5D, "ticks", 4D, "lava", 0.6D));
    MotionResult result = JET.step(body(MotionBody.Fluid.LAVA, Pose.SWIMMING), input(true, new Vec3(1, 0, 0)), READY,
        lava);

    assertThat(result.acted()).isTrue();
    assertThat(result.cue().id()).isEqualTo(LAVA_CUE);
  }

  @Test
  void hydroJetIgnoresPressWithoutChargesOrOutOfWater() {
    MotionResult empty = JET.step(body(MotionBody.Fluid.WATER, Pose.SWIMMING), input(true, new Vec3(1, 0, 0)),
        new MotionState(0, 0, 0, 0, Vec3.ZERO), TUNING);
    MotionResult dry = JET.step(body(MotionBody.Fluid.NONE, Pose.STANDING), input(true, new Vec3(1, 0, 0)), READY,
        TUNING);
    MotionResult standing = JET.step(body(MotionBody.Fluid.WATER, Pose.STANDING), input(true, new Vec3(1, 0, 0)),
        READY, TUNING);

    assertThat(empty.acted()).isFalse();
    assertThat(dry.acted()).isFalse();
    assertThat(standing.acted()).isFalse();
  }

  @Test
  void hydroJetSteersTowardTheLookAndEndsAfterItsTicks() {
    MotionState jetting = new MotionState(1, 0, SeaborneKernels.JETTING, 0, new Vec3(1, 0, 0));

    MotionResult steered = JET.step(body(MotionBody.Fluid.WATER, Pose.SWIMMING), input(false, new Vec3(0, 0, 1)),
        jetting, TUNING);

    assertThat(steered.acted()).isTrue();
    assertThat(steered.chargeSpend()).isZero();
    assertThat(steered.velocity().x()).isCloseTo(steered.velocity().z(), within(1.0E-9));
    assertThat(steered.velocity().length()).isCloseTo(1.5D, within(1.0E-9));

    MotionState spent = new MotionState(1, 0, SeaborneKernels.JETTING, 4, new Vec3(1, 0, 0));
    MotionResult ended = JET.step(body(MotionBody.Fluid.WATER, Pose.SWIMMING), input(false, new Vec3(1, 0, 0)), spent,
        TUNING);

    assertThat(ended.acted()).isFalse();
    assertThat(ended.state().phase()).isEqualTo(SeaborneKernels.IDLE);
  }

  @Test
  void hydroJetTakesLavaOnlyAtTheLentScale() {
    MotionResult refused = JET.step(body(MotionBody.Fluid.LAVA, Pose.STANDING), input(true, new Vec3(1, 0, 0)), READY,
        TUNING);
    MotionTuning lent = new MotionTuning(3, Map.of("speed", 1.5D, "lava", 0.5D));
    MotionResult accepted = JET.step(body(MotionBody.Fluid.LAVA, Pose.STANDING), input(true, new Vec3(1, 0, 0)), READY,
        lent);

    assertThat(refused.acted()).isFalse();
    assertThat(accepted.acted()).isTrue();
    assertThat(accepted.velocity().x()).isCloseTo(0.75D, within(1.0E-9));
  }

  @Test
  void hydroJetYieldsToTidecallerWhenAsked() {
    MotionTuning yielding = new MotionTuning(3, Map.of("yield", 1D));

    MotionResult result = JET.step(body(MotionBody.Fluid.WATER, Pose.SWIMMING), input(true, new Vec3(1, 0, 0)), READY,
        yielding);

    assertThat(result.acted()).isFalse();
  }

  @Test
  void tideDashNeedsWaterOrRainAndHonoursItsCooldown() {
    MotionAbility dash = SeaborneKernels.tideDash(BINDING, CUE);
    MotionTuning tuning = new MotionTuning(1, Map.of("distance", 6D, "ticks", 3D, "cooldown", 40D));

    MotionResult dry = dash.step(body(MotionBody.Fluid.NONE, Pose.STANDING), input(true, new Vec3(0, 0, 1)), READY,
        tuning);
    MotionResult rain = dash.step(body(MotionBody.Fluid.NONE, Pose.STANDING), input(true, new Vec3(0, 0, 1)), READY,
        new MotionTuning(1, Map.of("distance", 6D, "ticks", 3D, "rain", 1D)));
    MotionResult cooling = dash.step(body(MotionBody.Fluid.WATER, Pose.STANDING), input(true, new Vec3(0, 0, 1)),
        new MotionState(0, 5, 0, 0, Vec3.ZERO), tuning);

    assertThat(dry.acted()).isFalse();
    assertThat(rain.acted()).isTrue();
    assertThat(rain.velocity().z()).isCloseTo(2D, within(1.0E-9));
    assertThat(cooling.acted()).isFalse();
  }

  @Test
  void swimCapsSpeedAlongTheLook() {
    MotionResult result = SeaborneKernels.swim().step(body(MotionBody.Fluid.WATER, Pose.SWIMMING, new Vec3(0.9, 0, 0)),
        input(false, new Vec3(1, 0, 0)), READY, new MotionTuning(1, Map.of("accel", 0.1D, "cap", 0.5D)));

    assertThat(result.acted()).isTrue();
    assertThat(result.velocity().length()).isCloseTo(0.5D, within(1.0E-9));
  }

  @Test
  void breachLeapLaunchesWhenRisingOutOfTheWater() {
    MotionAbility leap = SeaborneKernels.breachLeap(CUE);
    MotionTuning tuning = new MotionTuning(1, Map.of("lift", 0.9D, "exit", 0.2D, "gravity", 0.5D));

    MotionResult swimming = leap.step(body(MotionBody.Fluid.WATER, Pose.SWIMMING), input(false, Vec3.UP), READY,
        tuning);
    MotionResult exit = leap.step(body(MotionBody.Fluid.NONE, Pose.STANDING, new Vec3(0, 0.4, 0)), input(false, Vec3.UP),
        swimming.state(), tuning);

    assertThat(swimming.acted()).isFalse();
    assertThat(swimming.state().phase()).isEqualTo(SeaborneKernels.IN_WATER);
    assertThat(exit.acted()).isTrue();
    assertThat(exit.velocity().y()).isCloseTo(0.9D, within(1.0E-9));
    assertThat(exit.gravityScale()).isCloseTo(0.5D, within(1.0E-9));
  }

  private static MotionBody body(MotionBody.Fluid fluid, Pose pose) {
    return body(fluid, pose, Vec3.ZERO);
  }

  private static MotionBody body(MotionBody.Fluid fluid, Pose pose, Vec3 velocity) {
    return new MotionBody() {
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
        return false;
      }

      @Override
      public boolean sprinting() {
        return pose == Pose.SWIMMING;
      }

      @Override
      public Fluid fluid() {
        return fluid;
      }

      @Override
      public Pose pose() {
        return pose;
      }

      @Override
      public double width() {
        return 0.6D;
      }

      @Override
      public double height() {
        return 0.6D;
      }

      @Override
      public Orientation orientation() {
        return Orientation.WORLD;
      }

      @Override
      public Optional<WallContact> wallContact(double reach) {
        return Optional.empty();
      }

      @Override
      public Id blockAt(double dx, double dy, double dz) {
        return Id.minecraft("water");
      }

      @Override
      public boolean collides(double dx, double dy, double dz) {
        return false;
      }

      @Override
      public double ledgeBelow(double maxDrop) {
        return 0D;
      }
    };
  }

  private static MotionInput input(boolean pressed, Vec3 look) {
    return new MotionInput() {
      @Override
      public boolean down(VanillaAction action) {
        return false;
      }

      @Override
      public boolean pressed(VanillaAction action) {
        return false;
      }

      @Override
      public boolean released(VanillaAction action) {
        return false;
      }

      @Override
      public boolean down(Id binding) {
        return pressed && BINDING.equals(binding);
      }

      @Override
      public boolean pressed(Id binding) {
        return pressed && BINDING.equals(binding);
      }

      @Override
      public boolean released(Id binding) {
        return false;
      }

      @Override
      public float forward() {
        return 1F;
      }

      @Override
      public float strafe() {
        return 0F;
      }

      @Override
      public Vec3 look() {
        return look;
      }

      @Override
      public long tick() {
        return 0L;
      }
    };
  }
}
