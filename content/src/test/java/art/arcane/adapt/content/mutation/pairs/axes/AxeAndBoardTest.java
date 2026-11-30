package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeSmash;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBlocking;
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

/** Axes leading Blocking, first ability: Axe and Board stores Counter Guard stacks for a Ground Smash. */
class AxeAndBoardTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillBlocking.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    axes.bench.player.inventory().setOffHand(FakeItem.of("shield"));
    zombie = MutationKit.zombie(axes.bench.world, 1.3D, 61D, 0.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void storedStacksAddDamageToTheSmash() {
    axes.bench.ability("axes", "blocking", AbilitySlot.FIRST, 1);
    hit(2);
    double before = zombie.damageTaken();

    axes.smash();

    SmashLanding.Smash plain = SmashLanding.numbers(axes.bench.player);
    double expected = AxeSmash.falloffValue(plain.damage() + 2D, plain.edgeDamage() + 2D, 0.8D, plain.radius());
    assertThat(zombie.damageTaken() - before).isCloseTo(expected, within(1.0E-6D));
  }

  @Test
  void theFirstLevelHoldsAtMostThreeStacks() {
    axes.bench.ability("axes", "blocking", AbilitySlot.FIRST, 1);

    hit(6);

    assertThat(GuardStacks.held(axes.bench.player)).isEqualTo(3);
  }

  @Test
  void withoutAShieldNoStacksBuild() {
    axes.bench.ability("axes", "blocking", AbilitySlot.FIRST, 3);
    axes.bench.player.inventory().setOffHand(FakeItem.empty());

    hit(3);

    assertThat(GuardStacks.held(axes.bench.player)).isZero();
  }

  private void hit(int times) {
    for (int i = 0; i < times; i++) {
      axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);
    }
  }
}
