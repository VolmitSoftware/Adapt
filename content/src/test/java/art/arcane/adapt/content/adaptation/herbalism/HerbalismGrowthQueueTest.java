package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.tick.TickPressure;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/** How the growth queues serve many players and drop the work of one who left. */
class HerbalismGrowthQueueTest {
  private static final int SAMPLES = 256;

  @TempDir
  Path data;

  private final Map<UUID, Integer> planned = new HashMap<>();
  private final WorldRef field = mock(WorldRef.class, withSettings().stubOnly());
  private int inspected;
  private int growthSteps;
  private SignatureBench bench;
  private Adaptation<?> owner;
  private HerbalismGrowthPulses pulses;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class));
    owner = bench.registry.getAdaptation(HerbalismReplant.ID);
    BlockRef crop = mock(BlockRef.class, withSettings().stubOnly());
    when(crop.type()).thenReturn(Id.minecraft("wheat"));
    when(crop.state()).thenReturn(FakeBlockState.of("wheat").with("age", "2"));
    when(field.blockAt(any(Loc.class))).thenAnswer(call -> {
      inspected++;
      return crop;
    });
    pulses = new HerbalismGrowthPulses(owner, new ConcurrentHashMap<>(), new HerbalismGrowthPulses.Planner() {
      @Override
      public HerbalismGrowthPulses.Pulse plan(PlayerRef player, int level) {
        planned.merge(player.uuid(), 1, Integer::sum);
        return new HerbalismGrowthPulses.Pulse(0D, SAMPLES, 1D, 0D, false);
      }

      @Override
      public boolean grows(PlayerRef player, Id block) {
        growthSteps++;
        return false; // Count the step without running the protection checks a real crop needs.
      }

      @Override
      public Loc center(PlayerRef player) {
        return new Loc(field, 0.5D, SignatureBench.Y, 0.5D);
      }

      @Override
      public int foodFloor(PlayerRef player) {
        return 0;
      }
    }, (PlayerRef player, int grown) -> {
    });
  }

  @AfterEach
  void stop() {
    TickPressure.reset();
    bench.close();
  }

  @Test
  void aPlayerWhoLeavesTakesTheirQueuedSamplesAlong() {
    learn(bench.profile);
    awaitLearners(1);
    pulses.tick();
    assertThat(pulses.hasDemand()).isTrue();

    pulses.forget(bench.player.uuid());
    assertThat(inspectedNextTick()).isZero();

    assertThat(pulses.hasDemand()).isFalse();
  }

  @Test
  void everyDuePlayerGetsATurnBeforeAnyGetsASecond() {
    learn(bench.profile);
    for (int i = 1; i < 40; i++) {
      FakePlayer player = bench.platform.player("Grower" + i, 0.5D, SignatureBench.Y, 0.5D);
      learn(bench.adapt.join(player));
    }
    awaitLearners(40);
    pulses.tick();
    assertThat(planned).hasSize(32).allSatisfy((UUID id, Integer times) -> assertThat(times).isOne());
    inspectedNextTick();
    assertThat(planned).hasSize(40);
  }

  /**
   * A full queue trims the next pulse and holds back the players behind it, so samples and growth steps skipped on slow
   * ticks would never be made up. Both must run at the calm rate.
   */
  @Test
  void slowTicksTakeNoGrowthFromASaturatedQueue() throws InterruptedException {
    learn(bench.profile);
    for (int i = 1; i < 40; i++) {
      FakePlayer player = bench.platform.player("Grower" + i, 0.5D, SignatureBench.Y, 0.5D);
      learn(bench.adapt.join(player));
    }
    awaitLearners(40);
    pulses.tick();
    inspectedNextTick(); // The limits are static: an earlier test may have spent this tick number.

    int calmSamples = 0;
    for (int i = 0; i < 20; i++) {
      calmSamples += inspectedNextTick();
    }
    slowTicks();
    int slowSamples = 0;
    for (int i = 0; i < 20; i++) {
      slowSamples += inspectedNextTick();
    }
    assertThat(calmSamples).isEqualTo(20 * 32);
    assertThat(slowSamples).isEqualTo(calmSamples);

    // Growth steps fall due up to three seconds after their sample, by wall time.
    Thread.sleep(3100L);
    inspectedNextTick();
    growthSteps = 0;
    for (int i = 0; i < 20; i++) {
      inspectedNextTick();
    }
    int slowSteps = growthSteps;
    TickPressure.reset();
    growthSteps = 0;
    for (int i = 0; i < 20; i++) {
      inspectedNextTick();
    }
    assertThat(growthSteps).isEqualTo(20 * 16);
    assertThat(slowSteps).isEqualTo(growthSteps);
  }

  private static void slowTicks() {
    for (int i = 0; i < 200; i++) {
      TickPressure.record(80D);
    }
  }

  private void learn(AdaptPlayer profile) {
    profile.getData().getSkillLine("herbalism").setAdaptation(owner, 1);
  }

  private void awaitLearners(int count) {
    bench.adapt.awaitTicks(() -> owner.learnedCandidates(0L).size() == count, 10_000L);
  }

  /** Samples read in the next tick. A growth step reads its block once too, so those are left out. */
  private int inspectedNextTick() {
    int before = inspected - growthSteps;
    bench.advance(1);
    pulses.tick();
    return inspected - growthSteps - before;
  }
}
