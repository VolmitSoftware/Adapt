package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillExcavation;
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

/** Axes leading Excavation, second ability: Rooting Smash sinks mobs into soft ground. */
class RootingSmashTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillExcavation.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 1.3D, 61D, 0.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aSmashOnDirtRootsTheMob() {
    axes.bench.ability("axes", "excavation", AbilitySlot.SECOND, 1);
    ground("dirt");

    axes.smash();

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(30);
  }

  @Test
  void theTopLevelHoldsTwoSeconds() {
    axes.bench.ability("axes", "excavation", AbilitySlot.SECOND, 3);
    ground("sand");

    axes.smash();

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(50);
  }

  @Test
  void aSmashOnStoneRootsNothing() {
    axes.bench.ability("axes", "excavation", AbilitySlot.SECOND, 3);
    ground("stone");

    axes.smash();

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  private void ground(String block) {
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        axes.bench.world.set(x, 60, z, block);
      }
    }
  }
}
