package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillEnchanting;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Enchanting, second ability: Brushed Tome can turn up an enchanted book. */
class BrushedTomeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSureChanceTurnsUpABook() {
    learn(1).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void theTopLevelTriplesTheChance() {
    BrushedTome tome = learn(3);

    assertThat(tome.chance(3)).isEqualTo(tome.chance(1) * 3D);
  }

  @Test
  void anUnfinishedBrushTurnsUpNothing() {
    learn(3).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    bench.world.set(new art.arcane.adapt.platform.value.BlockPos(2, SignatureBench.Y, 0),
        art.arcane.adapt.testkit.FakeBlockState.of("suspicious_sand"));

    bench.adapt.post(new art.arcane.adapt.platform.event.block.BlockBrushEvent(bench.player,
        bench.world.blockAt(2, SignatureBench.Y, 0), art.arcane.adapt.testkit.FakeBlockState.of("suspicious_sand")));

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private BrushedTome learn(int level) {
    bench.ability("discovery", "enchanting", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "enchanting", AbilitySlot.SECOND, BrushedTome.class);
  }
}
