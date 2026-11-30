package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Axes, second ability: Grove Aura ages saplings near you. */
class GroveAuraTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private GroveAura grove;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaplingNearYouGrowsAStage() {
    learn(1);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    BlockRef sapling = sapling(3);

    grove.onTick();

    assertThat(sapling.state().property("stage")).isEqualTo("1");
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theNextStageWaitsForTheInterval() {
    learn(3);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    BlockRef first = sapling(3);
    grove.onTick();
    BlockRef second = sapling(5);

    grove.onTick();

    assertThat(first.state().property("stage")).isEqualTo("1");
    assertThat(second.state().property("stage")).isEqualTo("0");
  }

  @Test
  void withoutWildgrowthSaplingsWait() {
    learn(3);
    BlockRef sapling = sapling(3);

    grove.onTick();

    assertThat(sapling.state().property("stage")).isEqualTo("0");
  }

  private void learn(int level) {
    bench.ability("herbalism", "axes", AbilitySlot.SECOND, level);
    grove = bench.handler("herbalism", "axes", AbilitySlot.SECOND, GroveAura.class);
  }

  private BlockRef sapling(int x) {
    bench.world.set(new BlockPos(x, SignatureBench.Y, 0), FakeBlockState.of("oak_sapling").with("stage", "0"));
    return bench.world.blockAt(x, SignatureBench.Y, 0);
  }
}
