package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillSwords;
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

/** Axes leading Swords, third ability: Flowing Axe builds attack speed from axe hits. */
class FlowingAxeTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillSwords.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void hitsBuildFlowUpToTheFirstLevelCap() {
    axes.bench.ability("axes", "swords", AbilitySlot.THIRD, 1);

    hit(5);

    FlowingAxe flow = axes.bench.handler("axes", "swords", AbilitySlot.THIRD, FlowingAxe.class);
    assertThat(flow.stacks(axes.bench.player)).isEqualTo(3);
    assertThat(axes.bench.player.modifiers(Attributes.ATTACK_SPEED)).isNotEmpty();
  }

  @Test
  void theTopLevelBuildsFurther() {
    axes.bench.ability("axes", "swords", AbilitySlot.THIRD, 3);

    hit(6);

    assertThat(axes.bench.handler("axes", "swords", AbilitySlot.THIRD, FlowingAxe.class).stacks(axes.bench.player))
        .isEqualTo(5);
  }

  @Test
  void withoutTheAbilityAxeHitsBuildNothing() {
    axes.bench.kit.mutate("axes", "swords");

    hit(3);

    assertThat(axes.bench.player.modifiers(Attributes.ATTACK_SPEED)).isEmpty();
  }

  private void hit(int times) {
    for (int i = 0; i < times; i++) {
      axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);
    }
  }
}
