package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Nether, first ability: Stem Feller fells a whole Nether fungus from one stem. */
class StemFellerTest {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillNether.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    axes.bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aStemFellsTheFungusAndGrantsFireResistanceAndBark() {
    axes.bench.ability("axes", "nether", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    fungus();

    cut();

    assertThat(axes.bench.world.blockAt(2, 65, 0).isAir()).isTrue();
    assertThat(axes.bench.world.blockAt(2, 64, 0).isAir()).isTrue();
    assertThat(axes.bench.player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(160);
    assertThat(axes.bench.player.absorption()).isPositive();
  }

  @Test
  void theTopLevelStacksMoreFireResistanceUpToItsCap() {
    axes.bench.ability("axes", "nether", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    fungus();

    cut();

    assertThat(axes.bench.player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(400);
  }

  @Test
  void standingUpLeavesTheFungus() {
    axes.bench.ability("axes", "nether", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    axes.bench.player.setSneaking(false);
    fungus();

    cut();

    assertThat(axes.bench.world.blockAt(2, 65, 0).type()).isEqualTo(Id.minecraft("nether_wart_block"));
  }

  private void fungus() {
    for (int y = 61; y <= 64; y++) {
      axes.bench.world.set(2, y, 0, "crimson_stem");
    }
    axes.bench.world.set(2, 65, 0, "nether_wart_block");
    axes.bench.world.set(1, 64, 0, "nether_wart_block");
    axes.bench.world.set(3, 64, 0, "shroomlight");
  }

  private void cut() {
    axes.bench.breakBlock(axes.bench.world.blockAt(2, 61, 0));
    axes.bench.world.set(2, 61, 0, "air");
    axes.bench.advance(2);
  }
}
