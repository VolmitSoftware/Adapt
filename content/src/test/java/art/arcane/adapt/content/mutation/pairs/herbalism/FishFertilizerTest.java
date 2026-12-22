package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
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
  void eachFishFillsFourLayersAtTheFirstLevel() {
    bench.ability("herbalism", "seaborne", AbilitySlot.SECOND, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.inventory().addItem(new FakeItem(COD, 2));

    BlockRef composter = compost();

    assertThat(composter.state().property("level")).isEqualTo("8");
    assertThat(bench.player.inventory().contains(COD, 1)).isFalse();
  }

  @Test
  void theTopLevelFillsEightLayersAFishAndStopsWhenFull() {
    bench.ability("herbalism", "seaborne", AbilitySlot.SECOND, 3);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.inventory().addItem(new FakeItem(COD, 5));

    BlockRef composter = compost();

    assertThat(composter.state().property("level")).isEqualTo("8");
    assertThat(bench.player.inventory().contains(COD, 4)).isTrue();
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

  @Test
  void aSneakingPunchOnTheComposterKeepsTheFish() {
    bench.ability("herbalism", "seaborne", AbilitySlot.SECOND, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.inventory().addItem(new FakeItem(COD, 2));
    bench.world.set(new BlockPos(1, 61, 1), FakeBlockState.of("composter").with("level", "0"));
    BlockRef composter = bench.world.blockAt(1, 61, 1);

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), composter, BlockFace.UP, composter.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));

    assertThat(bench.player.inventory().contains(COD, 2)).isTrue();
  }

  @Test
  void aFishFliesIntoTheBinAndTheCueNamesItAndTheNewLevel() {
    bench.ability("herbalism", "seaborne", AbilitySlot.SECOND, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.inventory().addItem(new FakeItem(COD, 2));

    try (HerbalismFlightLog flights = new HerbalismFlightLog(); HerbalismCueSpy spy = new HerbalismCueSpy()) {
      compost();

      assertThat(flights.all()).singleElement().satisfies((HerbalismFlightLog.Flight flight) -> {
        assertThat(flight.item().type()).isEqualTo(COD);
        assertThat(flight.item().amount()).isEqualTo(1);
        assertThat(flight.to().y()).isEqualTo(61D + 15D / 16D);
      });
      assertThat(spy.named("fish_compost")).singleElement().satisfies((HerbalismCueSpy.Sent sent) -> {
        assertThat(sent.args().id("fish", null)).isEqualTo(COD);
        assertThat(sent.args().integer("layers", -1)).isEqualTo(8);
      });
      assertThat(spy.sent("compost_fill")).isFalse();
    }
  }

  private BlockRef compost() {
    bench.world.set(new BlockPos(1, 61, 1), FakeBlockState.of("composter").with("level", "0"));
    BlockRef composter = bench.world.blockAt(1, 61, 1);
    HerbalismG1Fixtures.click(bench, composter);
    return composter;
  }
}
