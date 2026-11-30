package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Excavation, first ability: Stump Puller lifts the soil under a felled stump. */
class StumpPullerTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillExcavation.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    for (int y = 56; y <= 60; y++) {
      axes.bench.world.set(3, y, 3, "dirt");
    }
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aFellLiftsOneBlockOfSoilAtTheFirstLevel() {
    axes.bench.ability("axes", "excavation", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    noTreasure();

    axes.fell(3, 3);

    assertThat(axes.bench.world.blockAt(3, 60, 3).isAir()).isTrue();
    assertThat(axes.bench.world.blockAt(3, 59, 3).isAir()).isFalse();
  }

  @Test
  void theTopLevelLiftsThreeBlocks() {
    axes.bench.ability("axes", "excavation", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    noTreasure();

    axes.fell(3, 3);

    assertThat(axes.bench.world.blockAt(3, 58, 3).isAir()).isTrue();
    assertThat(axes.bench.world.blockAt(3, 57, 3).isAir()).isFalse();
  }

  @Test
  void stoneUnderTheStumpStays() {
    axes.bench.ability("axes", "excavation", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    axes.bench.world.set(3, 60, 3, "stone");

    axes.fell(3, 3);

    assertThat(axes.bench.world.blockAt(3, 60, 3).isAir()).isFalse();
  }

  private void noTreasure() {
    axes.bench.handler("axes", "excavation", AbilitySlot.FIRST, StumpPuller.class).getConfig().treasureShareByLevel =
        new double[]{0D, 0D, 0D};
  }
}
