package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTaming;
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

/** Axes leading Taming, second ability: Launch and Snap sends pets after what a Ground Smash launches. */
class LaunchAndSnapTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillTaming.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 1.3D, 61D, 0.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aPetLeapsAndBitesTheLaunchedMob() {
    axes.bench.ability("axes", "taming", AbilitySlot.SECOND, 1);
    AxesMob wolf = AxesMob.pet(axes.bench.platform, axes.bench.player, 3.5D, 0.5D);
    wolf.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);

    axes.smash();
    double smashed = zombie.damageTaken();
    axes.bench.advance(10);

    assertThat(zombie.damageTaken()).isGreaterThan(smashed);
    assertThat(wolf.velocity().lengthSquared()).isPositive();
  }

  @Test
  void theTopLevelBitesHarder() {
    axes.bench.ability("axes", "taming", AbilitySlot.SECOND, 3);
    AxesMob.pet(axes.bench.platform, axes.bench.player, 3.5D, 0.5D).setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);

    axes.smash();
    double smashed = zombie.damageTaken();
    axes.bench.advance(10);

    assertThat(zombie.damageTaken() - smashed).isGreaterThan(1.4D);
  }

  @Test
  void withoutPetsNothingBites() {
    axes.bench.ability("axes", "taming", AbilitySlot.SECOND, 3);

    axes.smash();
    double smashed = zombie.damageTaken();
    axes.bench.advance(10);

    assertThat(zombie.damageTaken()).isEqualTo(smashed);
  }
}
