package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Nether, second ability: Ash Smash sets mobs a Nether-ground smash launches alight. */
class AshSmashTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillNether.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 1.5D, 61D, 0.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aSmashOnNetherrackSetsTheLaunchedMobAlight() {
    axes.bench.ability("axes", "nether", AbilitySlot.SECOND, 1);
    ground("netherrack");

    axes.smash();

    assertThat(zombie.fireTicks()).isEqualTo(40);
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  @Test
  void aSmashOnSoulSandAlsoSlowsAndBurnsLongerAtTheTopLevel() {
    axes.bench.ability("axes", "nether", AbilitySlot.SECOND, 3);
    ground("soul_sand");

    axes.smash();

    assertThat(zombie.fireTicks()).isEqualTo(80);
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aSmashOnStoneLightsNothing() {
    axes.bench.ability("axes", "nether", AbilitySlot.SECOND, 3);
    ground("stone");

    axes.smash();

    assertThat(zombie.fireTicks()).isZero();
  }

  private void ground(String block) {
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        axes.bench.world.set(x, 60, z, block);
      }
    }
  }
}
