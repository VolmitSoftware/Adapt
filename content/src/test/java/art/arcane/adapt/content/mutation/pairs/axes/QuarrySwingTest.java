package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillPickaxes;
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

/** Axes leading Pickaxe, third ability: Quarry Swing hardens you when a cleave catches a crowd. */
class QuarrySwingTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving primary;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillPickaxes.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    primary = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void cleavingTwoMobsTwiceGivesResistance() {
    axes.bench.ability("axes", "pickaxe", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    MutationKit.zombie(axes.bench.world, 1.2D, 61D, 2.8D);

    hit(2);

    assertThat(axes.bench.player.effect(RESISTANCE).amplifier()).isZero();
  }

  @Test
  void theTopLevelReachesResistanceTwo() {
    axes.bench.ability("axes", "pickaxe", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    MutationKit.zombie(axes.bench.world, 1.2D, 61D, 2.8D);

    hit(6);

    assertThat(axes.bench.player.effect(RESISTANCE).amplifier()).isEqualTo(1);
  }

  @Test
  void aLoneTargetHardensNothing() {
    axes.bench.ability("axes", "pickaxe", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    hit(4);

    assertThat(axes.bench.player.hasEffect(RESISTANCE)).isFalse();
  }

  private void hit(int times) {
    for (int i = 0; i < times; i++) {
      axes.bench.kit.hit(axes.bench.player, primary, 1D, false);
    }
  }
}
