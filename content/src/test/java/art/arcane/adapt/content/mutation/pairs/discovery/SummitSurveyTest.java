package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Featherweight;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.ChunkStructures;
import art.arcane.adapt.platform.world.GeneratedStructure;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Kinetics, second ability: Summit Survey lists structures at a Moon Jump's top. */
class SummitSurveyTest {
  /** Server velocity Y per tick of a bot's jump on Paper 26.3, from the takeoff tick until the tick before landing. */
  private static final double[] LIVE_HOP_VELOCITY = {0.42D, 0.3332D, 0.248136D, 0.164773D, 0.083078D, 0.003016D,
      -0.075444D, -0.152335D, -0.227688D, -0.301535D, -0.373904D, -0.444826D};
  /** The same ticks' positions; the client's moves come in batches, so some rising ticks do not move at all. */
  private static final double[] LIVE_HOP_Y = {-56D, -55.2468D, -55.2468D, -54.998664D, -54.833891D, -54.747797D,
      -54.823241D, -54.823241D, -55.203264D, -55.203264D, -55.504799D, -55.878703D};
  private static final int FIRST_FALLING_TICK = 6;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillKinetics.class));
    bench.player.setOnGround(false);
    bench.player.setSneaking(true);
    bench.player.setVelocity(new Vec3(0D, -0.1D, 0D));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theTopOfAFeatherweightHopSetsTheSurveyOff() {
    learn(1);
    bench.upgrade("kinetics", Featherweight.class, 1);

    jump();

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void aLiveHopSetsTheSurveyOffOnceItStopsRisingThoughAMoveTickReadsFlat() {
    learn(1);
    bench.upgrade("kinetics", Featherweight.class, 1);
    bench.player.setVelocity(new Vec3(0D, LIVE_HOP_VELOCITY[0], 0D));
    bench.player.setMovement(Vec3.ZERO);
    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));

    int firstCue = -1;
    for (int tick = 1; tick < LIVE_HOP_VELOCITY.length && firstCue < 0; tick++) {
      bench.player.setVelocity(new Vec3(0D, LIVE_HOP_VELOCITY[tick], 0D));
      bench.player.setMovement(new Vec3(0D, LIVE_HOP_Y[tick] - LIVE_HOP_Y[tick - 1], 0D));
      bench.advance(1);
      if (DiscoveryBench.cued(bench)) {
        firstCue = tick;
      }
    }

    assertThat(firstCue).isBetween(FIRST_FALLING_TICK, LIVE_HOP_VELOCITY.length - 1);
  }

  @Test
  void theTopLevelListsSixStructures() {
    SummitSurvey survey = learn(3);

    assertThat(survey.listed(3)).isEqualTo(6);
    assertThat(survey.listed(1)).isEqualTo(3);
  }

  @Test
  void aPlainJumpSetsNothingOff() {
    learn(3);

    jump();

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  @Test
  void theNextHopCarriesTheSearchFartherOut() {
    SummitSurvey survey = learn(3);
    PairCooldowns.set(survey, 0L);
    bench.upgrade("kinetics", Featherweight.class, 1);
    GeneratedStructure village = new GeneratedStructure(Id.minecraft("village_plains"), Id.minecraft("jigsaw"),
        new Box(240D, 60D, 0D, 256D, 80D, 16D));
    bench.world.generated(new ChunkPos(15, 0),
        CompletableFuture.completedFuture(new ChunkStructures(List.of(village), List.of())));

    jump();
    sweep(survey, 60);
    bench.advance(110);
    assertThat(bench.player.actionBars()).noneMatch((String line) -> line.contains("Village"));

    jump();
    sweep(survey, 80);
    bench.advance(30);
    assertThat(bench.player.actionBars()).anyMatch((String line) -> line.contains("Village"));
  }

  /** Runs the search's passes by hand, since the ticker counts real time; the village needs more than 105 of them. */
  private static void sweep(SummitSurvey survey, int passes) {
    for (int pass = 0; pass < passes; pass++) {
      survey.onTick();
    }
  }

  private SummitSurvey learn(int level) {
    bench.ability("discovery", "kinetics", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "kinetics", AbilitySlot.SECOND, SummitSurvey.class);
  }

  private void jump() {
    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));
    bench.advance(10);
  }
}
