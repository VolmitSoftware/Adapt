package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class TragoulFidelityTest {
  @Test
  void aRisingServantStartsBelowItsFeetAndEasesUpToStand() {
    double depth = ServantRise.DEPTH;
    int ticks = ServantRise.RISE_TICKS;

    assertThat(ServantRise.depthAt(0, ticks, depth)).isEqualTo(depth);
    assertThat(ServantRise.depthAt(ticks, ticks, depth)).isZero();
    double previous = depth;
    for (int tick = 1; tick < ticks; tick++) {
      double now = ServantRise.depthAt(tick, ticks, depth);
      assertThat(now).isLessThan(previous).isGreaterThan(0D);
      previous = now;
    }
  }

  @Test
  void anOwnersServantsShareOneTint() {
    UUID owner = UUID.randomUUID();

    assertThat(ServantRise.ownerTint(owner)).isEqualTo(ServantRise.ownerTint(owner));
  }

  @Test
  void theDeathSenseGradientRunsFromPaleAtTheThresholdToDeepRedAtDeath() {
    Rgb pale = TragoulDeathSense.healthGradient(0.4D, 0.4D, false);
    Rgb dying = TragoulDeathSense.healthGradient(0D, 0.4D, false);
    Rgb half = TragoulDeathSense.healthGradient(0.2D, 0.4D, false);

    assertThat(pale).isEqualTo(new Rgb(235, 205, 195));
    assertThat(dying).isEqualTo(new Rgb(120, 0, 0));
    assertThat(half.red()).isBetween(dying.red(), pale.red());
    assertThat(TragoulDeathSense.healthGradient(0D, 0.4D, true).blue()).isGreaterThan(dying.blue());
  }

  @Test
  void theBloodWaveListsTheLinkedMobsInOrderOfTheShareTheyTook() {
    UUID small = UUID.randomUUID();
    UUID large = UUID.randomUUID();
    List<TragoulGlobe.Shared> linked = List.of(new TragoulGlobe.Shared(small, null, 1D),
        new TragoulGlobe.Shared(large, null, 4D));

    FxArgs args = TragoulGlobe.waveArgs(UUID.randomUUID(), linked, 8D);

    assertThat(args.integer("count", 0)).isEqualTo(2);
    assertThat(args.entity("t0", null)).isEqualTo(large);
    assertThat(args.entity("t1", null)).isEqualTo(small);
    assertThat(args.number("d0", 0D)).isEqualTo(4D);
  }

  @Test
  void theBloodWaveKeepsWithinTheCueArgumentLimitAndDropsTheSmallestShares() {
    List<TragoulGlobe.Shared> linked = new ArrayList<>();
    for (int index = 0; index < 20; index++) {
      linked.add(new TragoulGlobe.Shared(UUID.randomUUID(), null, index));
    }

    FxArgs args = TragoulGlobe.waveArgs(UUID.randomUUID(), linked, 8D);

    assertThat(args.names().size()).isLessThanOrEqualTo(FxArgs.MAX_ENTRIES);
    assertThat(args.integer("count", 0)).isEqualTo((FxArgs.MAX_ENTRIES - 3) / 2);
    assertThat(args.number("d0", 0D)).isEqualTo(19D);
  }

  @Test
  void thePlagueJumpKeepsWithinTheCueArgumentLimit() {
    WorldRef world = mock(WorldRef.class);
    List<Loc> hosts = new ArrayList<>();
    for (int index = 0; index < 40; index++) {
      hosts.add(new Loc(world, index, 64D, 0D));
    }

    FxArgs args = TragoulPlagueBearer.jumpArgs(hosts, 6D, false, 2);

    assertThat(args.names().size()).isLessThanOrEqualTo(FxArgs.MAX_ENTRIES);
    assertThat(args.integer("generation", 0)).isEqualTo(2);
  }

  @Test
  void flightResponsePushesEachJumpOffTheGroundAlongTheLook() {
    MotionResult result = TragOulDeclarations.flightResponse().step(
        new KernelBodies.Body(true), new KernelBodies.Input(VanillaAction.JUMP),
        MotionState.IDLE, new MotionTuning(1, Map.of("speed", 0.6D)));

    assertThat(result.acted()).isTrue();
    assertThat(result.velocity().x()).isEqualTo(0.6D);
    assertThat(result.chargeSpend()).isZero();
    assertThat(result.cue()).isNotNull();
  }
}
