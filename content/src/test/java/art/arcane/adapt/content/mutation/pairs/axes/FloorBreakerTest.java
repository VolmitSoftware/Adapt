package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Pickaxe, first ability: Floor Breaker cracks the stone floor around a Ground Smash. */
class FloorBreakerTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillPickaxes.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aPickaxeCanShredWithoutBecomingAShieldBreaker() {
    axes.bench.ability("axes", "pickaxe", AbilitySlot.FIRST, 3);
    SunderingCleave cleave = axes.learn("axes", SunderingCleave.ID, SunderingCleave.class, 3);
    FakeLiving enemy = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    axes.bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    assertThat(axes.bench.kit.hit(axes.bench.player, enemy, 4D, false).damage()).isBetween(6D, 7D);
    assertThat(cleave.stacks(axes.bench.player, enemy)).isOne();
    assertThat(ItemKinds.isAxe(axes.bench.player.inventory().mainHand())).isFalse();
    axes.bench.player.holding(FakeItem.tool("iron_shovel", 250));
    assertThat(AxesKit.countsAsAxe(axes.bench.player, axes.bench.player.inventory().mainHand())).isFalse();
  }

  @Test
  void aSmashOnStoneCracksTheRingAroundYourFeet() {
    axes.bench.ability("axes", "pickaxe", AbilitySlot.FIRST, 1);
    floor("stone");

    axes.smash();

    assertThat(axes.bench.world.blockAt(1, 60, 1).isAir()).isTrue();
    assertThat(axes.bench.world.blockAt(-1, 60, 0).isAir()).isTrue();
    assertThat(axes.bench.world.blockAt(0, 60, 0).isAir()).isFalse();
    assertThat(axes.bench.world.blockAt(2, 60, 0).isAir()).isFalse();
  }

  @Test
  void theTopLevelCracksTwoBlocksOut() {
    axes.bench.ability("axes", "pickaxe", AbilitySlot.FIRST, 3);
    floor("deepslate");

    axes.smash();

    assertThat(axes.bench.world.blockAt(2, 60, -2).isAir()).isTrue();
  }

  @Test
  void aSmashOnDirtBreaksNothing() {
    axes.bench.ability("axes", "pickaxe", AbilitySlot.FIRST, 3);
    floor("dirt");

    axes.smash();

    assertThat(axes.bench.world.blockAt(1, 60, 1).isAir()).isFalse();
  }

  private void floor(String block) {
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        axes.bench.world.set(x, 60, z, block);
      }
    }
  }
}
