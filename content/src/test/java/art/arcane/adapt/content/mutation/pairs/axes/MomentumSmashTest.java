package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeSmash;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Vec3;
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
import static org.assertj.core.api.Assertions.within;

/** Axes leading Agility, first ability: Momentum Smash puts a sprint's speed into a Ground Smash. */
class MomentumSmashTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillAgility.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 1.3D, 61D, 0.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aSprintingSmashHitsHarderAndThrowsForward() {
    axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 3);
    axes.bench.player.setSprinting(true);

    axes.smash(new Vec3(0D, 0D, 0.4D));

    double plain = SmashLanding.numbers(axes.bench.player).damage();
    assertThat(zombie.damageTaken()).isGreaterThan(plain);
    assertThat(zombie.velocity().z()).isPositive();
  }

  @Test
  void theFirstLevelAddsAFifthAtFullSpeed() {
    axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 1);
    axes.bench.player.setSprinting(true);

    axes.smash(new Vec3(0D, 0D, 0.4D));

    SmashLanding.Smash plain = SmashLanding.numbers(axes.bench.player);
    double expected = AxeSmash.falloffValue(plain.damage() * 1.2D, plain.edgeDamage() * 1.2D, 0.8D, plain.radius());
    assertThat(zombie.damageTaken()).isCloseTo(expected, within(1.0E-6D));
  }

  @Test
  void aStandingSmashStaysPlain() {
    axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 3);

    axes.smash();

    assertThat(zombie.velocity().z()).isZero();
  }
}
