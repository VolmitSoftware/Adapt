package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.blocking.FakeMotion;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class MountKernelsTest {
  private static final MotionTuning TUNING = MotionTuning.ofLevel(1);

  @Test
  void chargeDrivesTheMountForwardThenEnds() {
    MotionAbility mount = MountKernels.mount(TamingDeclarations.BIND_CHARGE);
    FakeMotion.Body body = FakeMotion.body();
    FakeMotion.Input input = FakeMotion.input();
    input.forward = 1.0F;
    input.bindingsPressed.add(TamingDeclarations.BIND_CHARGE);
    MotionResult start = mount.step(body, input, MotionState.IDLE, TUNING);
    assertThat(start.acted()).isTrue();
    assertThat(start.cue()).isNotNull();
    assertThat(start.velocity().z()).isCloseTo(0.6D, within(1.0E-9D));

    MotionState state = start.state();
    FakeMotion.Input riding = FakeMotion.input();
    for (int tick = 0; tick < 11; tick++) {
      MotionResult result = mount.step(body, riding, state, TUNING);
      assertThat(result.acted()).isTrue();
      state = result.state();
    }
    assertThat(mount.step(body, riding, state, TUNING).state().phase()).isEqualTo(MountKernels.IDLE);
  }

  @Test
  void chargeWaitsOutItsCooldown() {
    MotionAbility mount = MountKernels.mount(TamingDeclarations.BIND_CHARGE);
    FakeMotion.Input input = FakeMotion.input();
    input.forward = 1.0F;
    input.bindingsPressed.add(TamingDeclarations.BIND_CHARGE);
    assertThat(mount.step(FakeMotion.body(), input, MotionState.IDLE.withCooldown(5), TUNING).acted()).isFalse();
  }

  @Test
  void mountKeepsItsLavaSpeed() {
    FakeMotion.Body body = FakeMotion.body();
    body.fluid = MotionBody.Fluid.LAVA;
    FakeMotion.Input input = FakeMotion.input();
    input.forward = 1.0F;
    MotionResult result = MountKernels.mount(TamingDeclarations.BIND_CHARGE).step(body, input, MotionState.IDLE, TUNING);
    assertThat(result.velocity().z()).isCloseTo(0.3D, within(1.0E-9D));
  }

  @Test
  void jumpBonusOnlyWhenTuned() {
    FakeMotion.Input input = FakeMotion.input();
    input.pressed.add(art.arcane.adapt.api.input.VanillaAction.JUMP);
    MotionAbility mount = MountKernels.mount(TamingDeclarations.BIND_CHARGE);
    assertThat(mount.step(FakeMotion.body(), input, MotionState.IDLE, TUNING).acted()).isFalse();
    MotionTuning tuned = new MotionTuning(1, Map.of("jump", 0.9D));
    assertThat(mount.step(FakeMotion.body(), input, MotionState.IDLE, tuned).velocity().y()).isEqualTo(0.9D);
  }

  @Test
  void steedWalksWhereTheRiderLooksAndHops() {
    MotionAbility steed = MountKernels.steed(TamingDeclarations.BIND_STEED);
    FakeMotion.Input input = FakeMotion.input();
    input.forward = 1.0F;
    input.look = new Vec3(1.0D, 0.0D, 0.0D);
    MotionResult walk = steed.step(FakeMotion.body(), input, MotionState.IDLE, TUNING);
    assertThat(walk.velocity().x()).isCloseTo(0.18D, within(1.0E-9D));
    input.bindingsPressed.add(TamingDeclarations.BIND_STEED);
    assertThat(steed.step(FakeMotion.body(), input, MotionState.IDLE, TUNING).velocity().y()).isEqualTo(0.42D);
    assertThat(steed.step(FakeMotion.body(), FakeMotion.input(), MotionState.IDLE, TUNING).acted()).isFalse();
  }

  @Test
  void killRushSpendsTheGrantedCharge() {
    MotionAbility rush = MountKernels.killRush();
    assertThat(rush.step(FakeMotion.body(), FakeMotion.input(), MotionState.IDLE, TUNING).acted()).isFalse();
    MotionResult fired = rush.step(FakeMotion.body(), FakeMotion.input(), MotionState.IDLE.withCharges(1), TUNING);
    assertThat(fired.acted()).isTrue();
    assertThat(fired.chargeSpend()).isEqualTo(1);
    assertThat(fired.velocity().z()).isCloseTo(0.9D, within(1.0E-9D));
  }

  @Test
  void seaLegsFloatsInWaterOnly() {
    MotionAbility swim = MountKernels.seaLegs();
    FakeMotion.Body dry = FakeMotion.body();
    assertThat(swim.step(dry, FakeMotion.input(), MotionState.IDLE, TUNING).acted()).isFalse();
    FakeMotion.Body wet = FakeMotion.body();
    wet.fluid = MotionBody.Fluid.WATER;
    wet.velocity = new Vec3(0.0D, -0.2D, 0.0D);
    MotionResult sinking = swim.step(wet, FakeMotion.input(), MotionState.IDLE, TUNING);
    assertThat(sinking.velocity().y()).isGreaterThanOrEqualTo(0.0D);
    wet.velocity = new Vec3(0.0D, 0.5D, 0.0D);
    assertThat(swim.step(wet, FakeMotion.input(), MotionState.IDLE, TUNING).velocity().y()).isEqualTo(0.06D);
  }

  @Test
  void sureHoovesHopsFencesButNotWalls() {
    MotionAbility hooves = MountKernels.sureHooves();
    FakeMotion.Input input = FakeMotion.input();
    input.forward = 1.0F;
    FakeMotion.Body open = FakeMotion.body();
    assertThat(hooves.step(open, input, MotionState.IDLE, TUNING).acted()).isFalse();

    FakeMotion.Body step = FakeMotion.body();
    step.solid = (Vec3 offset) -> offset.y() < 1.0D;
    assertThat(hooves.step(step, input, MotionState.IDLE, TUNING).velocity().y()).isEqualTo(0.5D);

    FakeMotion.Body fence = FakeMotion.body();
    fence.solid = (Vec3 offset) -> offset.y() < 1.5D;
    assertThat(hooves.step(fence, input, MotionState.IDLE, TUNING).velocity().y()).isEqualTo(0.65D);

    FakeMotion.Body wall = FakeMotion.body();
    wall.solid = (Vec3 offset) -> true;
    assertThat(hooves.step(wall, input, MotionState.IDLE, TUNING).acted()).isFalse();
  }

  @Test
  void scoutRaisesTheMountToThePaceAndLeavesTheRiderAlone() {
    MotionAbility scout = MountKernels.scout();
    FakeMotion.Input input = FakeMotion.input();
    input.forward = 1.0F;
    input.look = new Vec3(1.0D, 0.0D, 0.0D);
    MotionTuning mounted = new MotionTuning(1, Map.of("pace", 0.5D, "minWidth", 0.5D));
    MotionResult run = scout.step(FakeMotion.body(), input, MotionState.IDLE, mounted);
    assertThat(run.acted()).isTrue();
    assertThat(run.velocity().x()).isCloseTo(0.5D, within(1.0E-9D));
    MotionTuning rider = new MotionTuning(1, Map.of("pace", 0.5D));
    assertThat(scout.step(FakeMotion.body(), input, MotionState.IDLE, rider).acted()).isFalse();
    FakeMotion.Body fast = FakeMotion.body();
    fast.velocity = new Vec3(0.8D, 0.0D, 0.0D);
    assertThat(scout.step(fast, input, MotionState.IDLE, mounted).acted()).isFalse();
  }
}
