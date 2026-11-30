package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Herbalism, second ability: Leaf Litter composts cut leaves into bone meal. */
class LeafLitterTest {
  private static final Id BONE_MEAL = Id.minecraft("bone_meal");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillHerbalism.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theTopLevelCompostsEightLeavesIntoOneMeal() {
    axes.bench.ability("axes", "herbalism", AbilitySlot.SECOND, 3);

    leaves(7);
    assertThat(axes.bench.count(BONE_MEAL)).isZero();
    leaves(1);

    assertThat(axes.bench.count(BONE_MEAL)).isEqualTo(1);
  }

  @Test
  void theFirstLevelNeedsSixteen() {
    axes.bench.ability("axes", "herbalism", AbilitySlot.SECOND, 1);

    leaves(15);

    assertThat(axes.bench.count(BONE_MEAL)).isZero();
  }

  @Test
  void leavesCutByHandCompostNothing() {
    axes.bench.ability("axes", "herbalism", AbilitySlot.SECOND, 3);
    axes.bench.player.holding(FakeItem.empty());

    leaves(8);

    assertThat(axes.bench.count(BONE_MEAL)).isZero();
  }

  private void leaves(int count) {
    for (int i = 0; i < count; i++) {
      axes.chop(1, 62, 0, "oak_leaves");
    }
  }
}
