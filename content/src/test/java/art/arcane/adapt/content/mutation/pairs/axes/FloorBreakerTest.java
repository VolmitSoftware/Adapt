package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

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
