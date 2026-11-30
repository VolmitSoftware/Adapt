package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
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

/** Axes leading Unarmed, third ability: Bark Knuckles adds fist damage per Bark Hide stack. */
class BarkKnucklesTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillUnarmed.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void barkHardensYourFists() {
    axes.bench.ability("axes", "unarmed", AbilitySlot.THIRD, 1);
    bark();
    int stacks = AxesKit.barkStacks(axes.bench.player);
    axes.bench.player.holding(FakeItem.empty());

    double punch = axes.bench.kit.hit(axes.bench.player, zombie, 1D, false).damage();

    assertThat(stacks).isPositive();
    assertThat(punch).isCloseTo(1D + stacks * 0.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelAddsAWholePointPerStack() {
    axes.bench.ability("axes", "unarmed", AbilitySlot.THIRD, 3);
    bark();
    int stacks = AxesKit.barkStacks(axes.bench.player);
    axes.bench.player.holding(FakeItem.empty());

    assertThat(axes.bench.kit.hit(axes.bench.player, zombie, 1D, false).damage()).isCloseTo(1D + stacks, within(1.0E-9D));
  }

  @Test
  void anAxeHitGetsNoFistBonus() {
    axes.bench.ability("axes", "unarmed", AbilitySlot.THIRD, 3);
    bark();

    assertThat(axes.bench.kit.hit(axes.bench.player, zombie, 1D, false).damage()).isEqualTo(1D);
  }

  private void bark() {
    for (int i = 0; i < 3; i++) {
      axes.chop(2, 61, 0, "oak_log");
    }
  }
}
