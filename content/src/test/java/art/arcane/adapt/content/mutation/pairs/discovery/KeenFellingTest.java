package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Axes, second ability: Keen Felling fells a tree from its marked heart log. */
class KeenFellingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillAxes.class));
    for (int y = 0; y < 6; y++) {
      bench.world.set(new BlockPos(0, SignatureBench.Y + y, 3), FakeBlockState.of("oak_log"));
    }
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void breakingTheMarkedHeartLogFellsTheTree() {
    KeenFelling felling = learn(1);
    felling.onTick();
    bench.advance(2);

    bench.breakBlock(bench.world.blockAt(0, SignatureBench.Y, 3));
    bench.advance(2);

    assertThat(logsLeft()).isLessThan(5);
  }

  @Test
  void theFirstLevelFellsAtMostItsLogLimit() {
    KeenFelling felling = learn(1);
    felling.getConfig().maxLogsByLevel = new int[]{2, 2, 2};
    felling.onTick();
    bench.advance(2);

    bench.breakBlock(bench.world.blockAt(0, SignatureBench.Y, 3));
    bench.advance(2);

    assertThat(logsLeft()).isEqualTo(4);
  }

  @Test
  void anUnmarkedLogBreaksAlone() {
    learn(3);

    bench.breakBlock(bench.world.blockAt(0, SignatureBench.Y, 3));
    bench.advance(2);

    assertThat(logsLeft()).isEqualTo(5);
  }

  private KeenFelling learn(int level) {
    bench.ability("discovery", "axes", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "axes", AbilitySlot.SECOND, KeenFelling.class);
  }

  private int logsLeft() {
    int left = 0;
    for (int y = 1; y < 6; y++) {
      left += bench.world.blockAt(0, SignatureBench.Y + y, 3).type().path().equals("oak_log") ? 1 : 0;
    }
    return left;
  }
}
