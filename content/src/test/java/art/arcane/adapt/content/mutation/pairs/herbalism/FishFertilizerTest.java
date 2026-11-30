package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Seaborne, second ability: Fish Fertilizer composts raw fish as several layers each. */
class FishFertilizerTest {
  private static final Id COD = Id.minecraft("cod");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillSeaborne.class));
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void eachFishFillsTwoLayersAtTheFirstLevel() {
    bench.ability("herbalism", "seaborne", AbilitySlot.SECOND, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.inventory().addItem(new FakeItem(COD, 2));

    BlockRef composter = compost();

    assertThat(composter.state().property("level")).isEqualTo("4");
    assertThat(bench.player.inventory().contains(COD, 1)).isFalse();
  }

  @Test
  void theTopLevelFillsFourLayersAFishAndStopsWhenFull() {
    bench.ability("herbalism", "seaborne", AbilitySlot.SECOND, 3);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.inventory().addItem(new FakeItem(COD, 5));

    BlockRef composter = compost();

    assertThat(composter.state().property("level")).isEqualTo("8");
    assertThat(bench.player.inventory().contains(COD, 3)).isTrue();
  }

  @Test
  void standingUpFillsNothing() {
    bench.ability("herbalism", "seaborne", AbilitySlot.SECOND, 3);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.setSneaking(false);
    bench.player.inventory().addItem(new FakeItem(COD, 2));

    BlockRef composter = compost();

    assertThat(composter.state().property("level")).isEqualTo("0");
  }

  private BlockRef compost() {
    bench.world.set(new BlockPos(1, 61, 1), FakeBlockState.of("composter").with("level", "0"));
    BlockRef composter = bench.world.blockAt(1, 61, 1);
    HerbalismG1Fixtures.click(bench, composter);
    return composter;
  }
}
