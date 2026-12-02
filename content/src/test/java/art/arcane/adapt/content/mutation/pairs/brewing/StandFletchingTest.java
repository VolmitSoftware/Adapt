package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Ranged, first ability: Stand Fletching tips arrows with a potion from your stand. */
class StandFletchingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillRanged.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void sneakClickingYourStandWithArrowsTipsEightOfThem() {
    bench.ability("brewing", "ranged", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "ranged", AbilitySlot.FIRST, StandFletching.class);
    BlockRef stand = stand();

    click(stand, 20);

    assertThat(bench.count(Id.minecraft("tipped_arrow"))).isEqualTo(8);
    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(12);
    assertThat(bench.world.brewingStand(stand.pos()).bottle(0).type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void theTopLevelTipsSixteen() {
    bench.ability("brewing", "ranged", AbilitySlot.FIRST, 3);
    BlockRef stand = stand();

    click(stand, 32);

    assertThat(bench.count(Id.minecraft("tipped_arrow"))).isEqualTo(16);
  }

  @Test
  void theSneakClickTipsWhereBindingsReachTheServer() {
    FakeBindings.install();
    try {
      bench.ability("brewing", "ranged", AbilitySlot.FIRST, 1);
      BlockRef stand = stand();

      click(stand, 20);

      assertThat(bench.count(Id.minecraft("tipped_arrow"))).isEqualTo(8);
    } finally {
      FakeBindings.uninstall();
    }
  }

  @Test
  void someoneElsesStandTipsNothing() {
    bench.ability("brewing", "ranged", AbilitySlot.FIRST, 3);
    BlockRef stand = stand();
    BlockOwners.setOwner(stand, UUID.randomUUID());

    click(stand, 20);

    assertThat(bench.count(Id.minecraft("tipped_arrow"))).isZero();
  }

  private BlockRef stand() {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, bench.player.uuid());
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    inside.setBottle(0, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    return stand;
  }

  private void click(BlockRef stand, int arrows) {
    ItemRef held = new FakeItem(Id.minecraft("arrow"), arrows);
    bench.player.holding(held);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        held, stand, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
