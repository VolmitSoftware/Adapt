package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Herbalism, third ability: Compost Fuel feeds your stand with bone meal. */
class CompostFuelTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillHerbalism.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void boneMealGivesYourStandTwoBrewsOfFuel() {
    bench.ability("brewing", "herbalism", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "herbalism", AbilitySlot.THIRD, CompostFuel.class);
    BlockRef stand = stand(bench.player.uuid());

    feed(stand);

    assertThat(bench.world.brewingStand(stand.pos()).fuelLevel()).isEqualTo(2);
    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(9);
  }

  @Test
  void theTopLevelGivesFour() {
    bench.ability("brewing", "herbalism", AbilitySlot.THIRD, 3);
    BlockRef stand = stand(bench.player.uuid());

    feed(stand);

    assertThat(bench.world.brewingStand(stand.pos()).fuelLevel()).isEqualTo(4);
  }

  @Test
  void aStandYouDoNotOwnTakesNoBoneMeal() {
    bench.ability("brewing", "herbalism", AbilitySlot.THIRD, 3);
    BlockRef stand = stand(UUID.randomUUID());

    feed(stand);

    assertThat(bench.world.brewingStand(stand.pos()).fuelLevel()).isZero();
  }

  private BlockRef stand(UUID owner) {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, owner);
    return stand;
  }

  private void feed(BlockRef stand) {
    ItemRef meal = new FakeItem(Id.minecraft("bone_meal"), 10);
    bench.player.holding(meal);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, meal,
        stand, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
