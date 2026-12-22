package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillPickaxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Pickaxe, second ability: Ore Hatchet splits ore out of the wall with a throw. */
class OreHatchetTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillPickaxes.class));
    for (int y = 62; y <= 70; y++) {
      axes.bench.world.set(0, y, 9, "iron_ore");
    }
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aThrowSplitsFourOresAtTheFirstLevel() {
    axes.bench.ability("axes", "pickaxe", AbilitySlot.SECOND, 1);

    axes.land(axes.thrown("iron_axe"), axes.bench.world.blockAt(0, 62, 9));

    assertThat(ores()).isEqualTo(5);
  }

  @Test
  void theSecondLevelFollowsTheVein() {
    axes.bench.ability("axes", "pickaxe", AbilitySlot.SECOND, 2);

    axes.land(axes.thrown("iron_axe"), axes.bench.world.blockAt(0, 62, 9));

    assertThat(ores()).isEqualTo(1);
  }

  @Test
  void aThrowIntoStoneSplitsNothing() {
    axes.bench.ability("axes", "pickaxe", AbilitySlot.SECOND, 3);
    axes.bench.world.set(0, 62, 9, "stone");

    axes.land(axes.thrown("iron_axe"), axes.bench.world.blockAt(0, 62, 9));

    assertThat(ores()).isEqualTo(8);
  }

  private int ores() {
    int left = 0;
    for (int y = 62; y <= 70; y++) {
      left += axes.bench.world.blockAt(0, y, 9).type().path().equals("iron_ore") ? 1 : 0;
    }
    return left;
  }
}
