package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.HurtCooldownMob;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Hunter, third ability: Spreading Wounds trails wounded side targets and bites trailed ones. */
class SpreadingWoundsTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving primary;
  private FakeLiving side;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillHunter.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    primary = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    side = MutationKit.zombie(axes.bench.world, 1.2D, 61D, 2.8D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aWoundedSideTargetIsTrailedAndTheNextCleaveBitesHarder() {
    axes.bench.ability("axes", "hunter", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    side.setHealth(side.maxHealth() * 0.4D);

    swing();
    double first = side.damageTaken();
    swing();
    double second = side.damageTaken() - first;

    assertThat(second - first).isEqualTo(3D);
  }

  @Test
  void theBiteLandsInsideTheHurtCooldownTheCleaveOpened() {
    HurtCooldownMob guarded = HurtCooldownMob.zombie(axes.bench.world, 1.2D, 61D, 2.8D);
    side.remove();
    axes.bench.ability("axes", "hunter", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    guarded.setHealth(guarded.maxHealth() * 0.4D);

    swing();
    double first = guarded.damageTaken();
    guarded.setNoDamageTicks(0);
    swing();
    double second = guarded.damageTaken() - first;

    assertThat(first).isPositive();
    assertThat(second - first).isEqualTo(3D);
  }

  @Test
  void aHealthySideTargetIsNotTrailed() {
    axes.bench.ability("axes", "hunter", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    swing();
    double first = side.damageTaken();
    swing();

    assertThat(side.damageTaken() - first).isEqualTo(first);
  }

  @Test
  void withoutTheAbilityTrailedTargetsTakeNoExtra() {
    axes.bench.kit.mutate("axes", "hunter");
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    side.setHealth(side.maxHealth() * 0.4D);

    swing();
    double first = side.damageTaken();
    swing();

    assertThat(side.damageTaken() - first).isEqualTo(first);
  }

  private void swing() {
    axes.bench.kit.hit(axes.bench.player, primary, 2D, false);
  }
}
