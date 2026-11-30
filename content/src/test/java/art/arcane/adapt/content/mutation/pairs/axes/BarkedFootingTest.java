package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Kinetics, third ability: Barked Footing turns Bark Hide stacks into knockback resistance. */
class BarkedFootingTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillKinetics.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void barkStacksGiveKnockbackResistance() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.THIRD, 1);

    chop(3);

    assertThat(AxesKit.barkStacks(axes.bench.player)).isPositive();
    assertThat(axes.bench.player.modifiers(Attributes.KNOCKBACK_RESISTANCE)).isNotEmpty();
  }

  @Test
  void theResistanceStaysUnderTheCap() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.THIRD, 3);

    chop(6);

    double resist = axes.bench.player.modifiers(Attributes.KNOCKBACK_RESISTANCE).get(0).amount();
    assertThat(resist).isEqualTo(Math.min(0.8D, AxesKit.barkStacks(axes.bench.player) * 0.10D));
  }

  @Test
  void withoutTheAbilityBarkGivesNoResistance() {
    axes.bench.kit.mutate("axes", "kinetics");

    chop(3);

    assertThat(axes.bench.player.modifiers(Attributes.KNOCKBACK_RESISTANCE)).isEmpty();
  }

  private void chop(int logs) {
    for (int i = 0; i < logs; i++) {
      axes.chop(2, 61, 0, "oak_log");
    }
  }
}
