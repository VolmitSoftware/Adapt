package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Axes, first ability: Orchard Shake shakes the trees a Harvest Moon sweep reaches. */
class OrchardShakeTest {
  private static final Id LEAVES = Id.minecraft("oak_leaves");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillAxes.class));
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
  }

  @AfterEach
  void stop() {
    FakeBreakWaves.uninstall();
    bench.close();
  }

  @Test
  void aSweepShakesTheTreeBesideTheFieldAndTheLeavesStay() {
    learn(1);
    tree(4);

    sweep(2);

    assertThat(bench.count(LEAVES)).isPositive();
    assertThat(bench.world.blockAt(4, SignatureBench.Y + 4, 0).type()).isEqualTo(LEAVES);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aSweepBrokenAsAWaveShakesTheTreeOnceTheWaveEnds() {
    FakeBreakWaves waves = FakeBreakWaves.install();
    learn(1);
    tree(4);

    sweep(2);
    assertThat(waves.running()).isTrue();
    bench.advance(40);

    assertThat(waves.running()).isFalse();
    assertThat(bench.count(LEAVES)).isPositive();
  }

  @Test
  void aShakenTreeRestsUntilItsCooldownEnds() {
    learn(3);
    tree(4);
    sweep(2);
    int first = bench.count(LEAVES);
    bench.player.setCooldown(Id.minecraft("iron_hoe"), 0);

    sweep(3);

    assertThat(bench.count(LEAVES)).isEqualTo(first);
  }

  @Test
  void aTreeOutOfReachIsNotShaken() {
    learn(1);
    tree(9);

    sweep(2);

    assertThat(bench.count(LEAVES)).isZero();
  }

  private void learn(int level) {
    bench.ability("herbalism", "axes", AbilitySlot.FIRST, level);
    assertThat(bench.handler("herbalism", "axes", AbilitySlot.FIRST, OrchardShake.class)).isNotNull();
    bench.upgrade("herbalism", HarvestMoon.class, 1);
  }

  private void tree(int x) {
    for (int y = 0; y < 4; y++) {
      bench.world.set(new BlockPos(x, SignatureBench.Y + y, 0), FakeBlockState.of("oak_log"));
    }
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        bench.world.set(new BlockPos(x + dx, SignatureBench.Y + 4, dz), FakeBlockState.of("oak_leaves"));
      }
    }
  }

  private void sweep(int z) {
    bench.world.set(new BlockPos(1, SignatureBench.Y - 1, z), FakeBlockState.of("soul_sand"));
    bench.world.set(new BlockPos(1, SignatureBench.Y, z), FakeBlockState.of("nether_wart").with("age", "7"));
    BlockRef crop = bench.world.blockAt(1, SignatureBench.Y, z);
    HerbalismG4Tests.click(bench, crop);
  }
}
