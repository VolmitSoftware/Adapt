package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BurningCleaveTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillAxes.class, "axes");
    NetherBench.disable(Id.adapt("nether/magma_skin"));
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void fightingOnFireSpreadsFireThroughTheCone() {
    nether.learn(AbilitySlot.FIRST, 1, BurningCleave.class);
    FakeLiving primary = nether.zombie(0.5D, 2D);
    FakeLiving beside = nether.zombie(1.2D, 2.2D);
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));
    nether.bench.player.setFireTicks(100);

    nether.bench.kit.hit(nether.bench.player, primary, 4D, false);

    assertThat(beside.fireTicks()).isPositive();
  }

  @Test
  void theSpreadIsCappedByLevel() {
    BurningCleave ability = nether.learn(AbilitySlot.FIRST, 1, BurningCleave.class);
    ability.getConfig().spreadByLevel = new int[]{0, 0, 0};
    FakeLiving primary = nether.zombie(0.5D, 2D);
    FakeLiving beside = nether.zombie(1.2D, 2.2D);
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));
    nether.bench.player.setFireTicks(100);

    nether.bench.kit.hit(nether.bench.player, primary, 4D, false);

    assertThat(beside.fireTicks()).isZero();
  }

  @Test
  void withoutFireNothingSpreads() {
    nether.learn(AbilitySlot.FIRST, 3, BurningCleave.class);
    FakeLiving primary = nether.zombie(0.5D, 2D);
    FakeLiving beside = nether.zombie(1.2D, 2.2D);
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));

    nether.bench.kit.hit(nether.bench.player, primary, 4D, false);

    assertThat(beside.fireTicks()).isZero();
  }
}
