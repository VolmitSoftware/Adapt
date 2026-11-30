package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Agility, second ability: Hatchet Tether pulls you to an axe stuck in a block. */
class HatchetTetherTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void anAxeInABlockPullsYouToItWithTheAxeBackInHand() {
    axes.bench.ability("axes", "agility", AbilitySlot.SECOND, 1);

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));

    assertThat(axes.bench.player.velocity().z()).isPositive();
    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_axe"));
  }

  @Test
  void aFarAnchorNeedsAHigherLevel() {
    axes.bench.ability("axes", "agility", AbilitySlot.SECOND, 1);
    axes.land(axes.stamped(12D), axes.bench.world.blockAt(0, 62, 13));
    assertThat(axes.bench.player.velocity().z()).isZero();

    axes.bench.kit.learn("axes", "agility", AbilitySlot.SECOND, 2);
    axes.land(axes.stamped(12D), axes.bench.world.blockAt(0, 62, 13));
    assertThat(axes.bench.player.velocity().z()).isPositive();
  }

  @Test
  void withoutTheAbilityNothingPulls() {
    axes.bench.kit.mutate("axes", "agility");

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));

    assertThat(axes.bench.player.velocity().z()).isZero();
  }
}
