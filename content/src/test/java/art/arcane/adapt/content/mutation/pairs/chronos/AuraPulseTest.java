package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Who a pass of the shared aura pulse reaches, shown with Tide Accelerate cracking a turtle egg beside the player. */
class AuraPulseTest {
  private static final int ONLINE = 100;
  /** Enough samples that one pass always finds the egg somewhere in Time Lord's aura. */
  private static final int SAMPLES = 40_000;
  private static final BlockPos EGG = new BlockPos(2, SignatureBench.Y, 0);

  @TempDir
  Path data;

  private SignatureBench bench;
  private TideAccelerate tide;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillSeaborne.class));
    bench.ability("chronos", "seaborne", AbilitySlot.SECOND, 2);
    WatchBench.learnTimeLord(bench);
    tide = bench.handler("chronos", "seaborne", AbilitySlot.SECOND, TideAccelerate.class);
    tide.getConfig().samples = SAMPLES;
    tide.getConfig().growChanceByLevel = new double[]{1D, 1D, 1D};
    bench.world.set(EGG, FakeBlockState.of("turtle_egg").with("hatch", "0"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPassSchedulesOneTaskForTheLearnerAndNoneForTheOtherPlayers() {
    tide.getConfig().samples = 0;
    List<FakePlayer> others = new ArrayList<>();
    for (int index = 1; index < ONLINE; index++) {
      others.add(bench.platform.player("Other" + index, 0.5D, SignatureBench.Y, 0.5D));
    }
    int before = tasks(bench.player);
    int othersBefore = others.stream().mapToInt(this::tasks).sum();

    tide.onTick();

    assertThat(tasks(bench.player) - before).isEqualTo(1);
    assertThat(others.stream().mapToInt(this::tasks).sum()).isEqualTo(othersBefore);
  }

  @Test
  void aPlayerWhoLearnsItAfterJoiningIsInTheNextPass() {
    tide.getConfig().samples = 0;
    FakePlayer late = bench.platform.player("Late", 0.5D, SignatureBench.Y, 0.5D);
    MutationKit kit = new MutationKit(bench.adapt, bench.adapt.join(late));
    int joined = tasks(late);
    tide.onTick();
    assertThat(tasks(late)).isEqualTo(joined);

    kit.mutate("chronos", "seaborne");
    kit.learn("chronos", "seaborne", AbilitySlot.SECOND, 1);
    int learned = tasks(late);
    tide.onTick();

    assertThat(tasks(late)).isEqualTo(learned + 1);
  }

  @Test
  void passesStopWithTheLastLearnerAndStartWithTheNext() {
    assertThat(tide.hasTickDemand()).isTrue();

    learn(0);
    assertThat(tide.hasTickDemand()).isFalse();
    tide.onTick();
    assertThat(hatch()).isEqualTo("0");

    learn(2);
    assertThat(tide.hasTickDemand()).isTrue();
    tide.onTick();
    assertThat(hatch()).isNotEqualTo("0");
  }

  @Test
  void thePulseWaitsForThePlayersOwnThread() {
    queuePulse();
    assertThat(hatch()).isEqualTo("0");

    bench.advance(1);

    assertThat(hatch()).isNotEqualTo("0");
  }

  @Test
  void aPlayerWhoUnlearnsItBeforeTheirTaskRunsGetsNoPulse() {
    queuePulse();
    learn(0);

    bench.advance(1);

    assertThat(hatch()).isEqualTo("0");
  }

  @Test
  void aPlayerWhoDiesBeforeTheirTaskRunsGetsNoPulse() {
    queuePulse();
    bench.player.setHealth(0D);

    bench.advance(1);

    assertThat(hatch()).isEqualTo("0");
  }

  @Test
  void aPlayerWhoLeavesBeforeTheirTaskRunsGetsNoPulse() {
    queuePulse();
    bench.player.setOnline(false);

    bench.advance(1);

    assertThat(hatch()).isEqualTo("0");
  }

  /** Runs a pass whose task for the player waits for the next tick, as on Folia. */
  private void queuePulse() {
    bench.platform.scheduler().foreign(bench.player);
    tide.onTick();
  }

  private void learn(int level) {
    bench.kit.learn("chronos", "seaborne", AbilitySlot.SECOND, level);
  }

  private int tasks(PlayerRef player) {
    return bench.platform.scheduler().entityTaskDelays(player).size();
  }

  private String hatch() {
    BlockRef egg = bench.world.blockAt(EGG.x(), EGG.y(), EGG.z());
    return egg.state().property("hatch");
  }
}
