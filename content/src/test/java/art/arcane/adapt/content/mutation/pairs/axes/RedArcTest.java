package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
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
import static org.assertj.core.api.Assertions.within;

/** Axes leading Swords, first ability: Red Arc bleeds the mobs a cleave catches. */
class RedArcTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving primary;
  private FakeLiving side;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillSwords.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    primary = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    side = MutationKit.zombie(axes.bench.world, 1.2D, 61D, 2.8D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aCleavedMobBleedsAfterTheSwing() {
    axes.bench.ability("axes", "swords", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    axes.bench.kit.hit(axes.bench.player, primary, 2D, false);
    double struck = side.damageTaken();
    axes.bench.advance(20);

    assertThat(side.damageTaken()).isGreaterThan(struck);
  }

  @Test
  void theTopLevelBleedsHarder() {
    axes.bench.ability("axes", "swords", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    axes.bench.kit.hit(axes.bench.player, primary, 2D, false);
    double struck = side.damageTaken();
    axes.bench.advance(6);

    double bled = side.damageTaken() - struck;
    assertThat(bled).isPositive();
    assertThat(Math.round(bled / 0.9D) * 0.9D).isCloseTo(bled, within(1.0E-9D));
  }

  @Test
  void withoutTheAbilityNothingBleeds() {
    axes.bench.kit.mutate("axes", "swords");
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    axes.bench.kit.hit(axes.bench.player, primary, 2D, false);
    double struck = side.damageTaken();
    axes.bench.advance(20);

    assertThat(side.damageTaken()).isEqualTo(struck);
  }
}
