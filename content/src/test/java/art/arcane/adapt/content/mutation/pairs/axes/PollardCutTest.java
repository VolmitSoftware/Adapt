package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Herbalism, third ability: Pollard Cut harvests and replants ripe berries in the swing. */
class PollardCutTest {
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id BERRIES = Id.minecraft("sweet_berries");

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
  void aSwingHarvestsARipeBushAndLeavesItGrowing() {
    axes.bench.ability("axes", "herbalism", AbilitySlot.THIRD, 1);
    bush(0, 2, "3");

    swing();

    assertThat(axes.bench.world.blockAt(0, 62, 2).state().property("age")).isEqualTo("1");
    assertThat(axes.bench.count(BERRIES)).isEqualTo(2);
  }

  @Test
  void theFirstLevelHarvestsAtMostTwo() {
    axes.bench.ability("axes", "herbalism", AbilitySlot.THIRD, 1);
    bush(0, 2, "3");
    bush(1, 2, "3");
    bush(-1, 2, "3");

    swing();

    assertThat(axes.bench.count(BERRIES)).isEqualTo(4);
  }

  @Test
  void anUnripeBushIsLeftAlone() {
    axes.bench.ability("axes", "herbalism", AbilitySlot.THIRD, 3);
    bush(0, 2, "1");

    swing();

    assertThat(axes.bench.count(BERRIES)).isZero();
  }

  private void bush(int x, int z, String age) {
    axes.bench.world.set(new BlockPos(x, 62, z), new FakeBlockState(BUSH, Map.of("age", age)));
  }

  private void swing() {
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        axes.bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
