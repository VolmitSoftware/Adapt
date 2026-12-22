package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Seaborne, second ability: Tide Accelerate cracks turtle eggs from level 2. */
class TideAccelerateTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aShellAgesOnlyTheConnectedClutchToTheLastStage() {
    bench.ability("chronos", "seaborne", AbilitySlot.SECOND, 2);
    WatchBench.learnTimeLord(bench);
    BlockRef first = egg();
    BlockRef next = egg(2);
    BlockRef distant = egg(4);
    bench.player.holding(FakeItem.of("nautilus_shell"));
    bench.player.setSneaking(true);
    assertThat(AuraBench.use(bench, first).isCancelled()).isTrue();
    assertThat(first.state().property("hatch")).isEqualTo("2");
    assertThat(next.state().property("hatch")).isEqualTo("2");
    assertThat(distant.state().property("hatch")).isEqualTo("0");
  }

  @Test
  void aShellCannotBypassTheFirstLevelLimit() {
    bench.ability("chronos", "seaborne", AbilitySlot.SECOND, 1);
    WatchBench.learnTimeLord(bench);
    BlockRef first = egg();
    bench.player.holding(FakeItem.of("nautilus_shell"));
    bench.player.setSneaking(true);
    assertThat(AuraBench.use(bench, first).isCancelled()).isFalse();
    assertThat(first.state().property("hatch")).isEqualTo("0");
  }

  @Test
  void aTurtleEggCracksAtTheSecondLevel() {
    bench.ability("chronos", "seaborne", AbilitySlot.SECOND, 2);
    WatchBench.learnTimeLord(bench);
    BlockRef egg = egg();
    TideAccelerate handler = bench.handler("chronos", "seaborne", AbilitySlot.SECOND, TideAccelerate.class);
    handler.getConfig().samples = 4000;
    handler.getConfig().growChanceByLevel = new double[]{1D, 1D, 1D};

    handler.pulse(bench.player, 2D);

    assertThat(egg.state().property("hatch")).isEqualTo("1");
  }

  @Test
  void theFirstLevelLeavesEggsAlone() {
    bench.ability("chronos", "seaborne", AbilitySlot.SECOND, 1);
    WatchBench.learnTimeLord(bench);
    BlockRef egg = egg();
    TideAccelerate handler = bench.handler("chronos", "seaborne", AbilitySlot.SECOND, TideAccelerate.class);
    handler.getConfig().samples = 4000;
    handler.getConfig().growChanceByLevel = new double[]{1D, 1D, 1D};

    handler.pulse(bench.player, 2D);

    assertThat(egg.state().property("hatch")).isEqualTo("0");
  }

  private BlockRef egg() {
    return egg(1);
  }

  private BlockRef egg(int x) {
    bench.world.set(new BlockPos(x, SignatureBench.Y, 0), FakeBlockState.of("turtle_egg").with("hatch", "0"));
    return bench.world.blockAt(x, SignatureBench.Y, 0);
  }
}
