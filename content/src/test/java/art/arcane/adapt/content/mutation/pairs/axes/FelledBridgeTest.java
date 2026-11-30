package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Architect, third ability: Felled Bridge lays a felled tree across a gap. */
class FelledBridgeTest {
  private static final Id LOG = Id.minecraft("oak_log");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillArchitect.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    axes.bench.player.inventory().setItem(10, new FakeItem(LOG, 20));
    axes.bench.world.set(3, 60, 3, "dirt");
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aTreeByADropBridgesItAwayFromYou() {
    axes.bench.ability("axes", "architect", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", Timberfall.class, 1);

    axes.fell(3, 3);

    assertThat(axes.bench.world.blockAt(4, 60, 3).type()).isEqualTo(LOG);
    assertThat(axes.bench.world.blockAt(9, 60, 3).type()).isEqualTo(LOG);
    assertThat(axes.bench.world.blockAt(10, 60, 3).isAir()).isTrue();
  }

  @Test
  void theBridgeStopsAtSolidGround() {
    axes.bench.ability("axes", "architect", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    axes.bench.world.set(6, 60, 3, "stone");

    axes.fell(3, 3);

    assertThat(axes.bench.world.blockAt(5, 60, 3).type()).isEqualTo(LOG);
    assertThat(axes.bench.world.blockAt(7, 60, 3).isAir()).isTrue();
  }

  @Test
  void aTreeOnSolidGroundLaysNothing() {
    axes.bench.ability("axes", "architect", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    axes.bench.world.set(4, 60, 3, "dirt");

    axes.fell(3, 3);

    assertThat(axes.bench.world.blockAt(5, 60, 3).isAir()).isTrue();
  }
}
