package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryMoveItemEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Crafting, second ability: Compact Vials lets finished brews stack with identical ones. */
class CompactVialsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private BlockRef block;
  private BrewingStandRef stand;
  private CompactVials vials;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillCrafting.class));
    BrewTestKit.registries(bench.platform);
    block = bench.world.set(0, SignatureBench.Y, 0, "brewing_stand").blockAt(0, SignatureBench.Y, 0);
    stand = bench.world.brewingStand(new BlockPos(0, SignatureBench.Y, 0));
    BlockOwners.setOwner(block, bench.player.uuid());
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void learn(int level) {
    bench.ability("brewing", "crafting", AbilitySlot.SECOND, level);
    vials = bench.handler("brewing", "crafting", AbilitySlot.SECOND, CompactVials.class);
  }

  private List<ItemRef> brew(ItemRef... results) {
    List<ItemRef> finished = new ArrayList<>(List.of(results));
    List<ItemRef> bases = new ArrayList<>();
    for (int slot = 0; slot < results.length; slot++) {
      bases.add(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")));
    }
    return bench.adapt.post(new BrewEvent(block, FakeItem.of("blaze_powder"), bases, finished, 10, 0)).results();
  }

  private static ItemRef potion(String vanilla) {
    return Potions.vanilla(Potions.Type.REGULAR, Id.minecraft(vanilla));
  }

  private static ItemRef splash(String vanilla) {
    return Potions.vanilla(Potions.Type.SPLASH, Id.minecraft(vanilla));
  }

  @Test
  void identicalBrewedStrengthStacksToFourAtLevelOne() {
    learn(1);

    List<ItemRef> results = brew(potion("strength"), potion("strength"), potion("strength"));

    assertThat(results).allSatisfy((ItemRef bottle) -> assertThat(bottle.maxStackSize()).isEqualTo(4));
  }

  @Test
  void theTopLevelStacksLastingBrewsToSixteen() {
    learn(3);

    assertThat(brew(potion("strength")).getFirst().maxStackSize()).isEqualTo(16);
  }

  @Test
  void healingSplashStacksToAtMostFour() {
    learn(3);

    assertThat(brew(splash("healing")).getFirst().maxStackSize()).isEqualTo(4);
  }

  @Test
  void awkwardAndWaterBasesNeverStack() {
    learn(3);

    List<ItemRef> results = brew(potion("awkward"), potion("water"));

    assertThat(results).allSatisfy((ItemRef bottle) -> assertThat(bottle.maxStackSize()).isNotIn(4, 8, 16));
    assertThat(vials.size(potion("awkward"), 3)).isEqualTo(1);
    assertThat(vials.size(potion("thick"), 3)).isEqualTo(1);
  }

  @Test
  void aStandSomeoneElseOwnsIsLeftAlone() {
    learn(3);
    BlockOwners.setOwner(block, java.util.UUID.randomUUID());

    assertThat(brew(potion("strength")).getFirst().maxStackSize()).isNotEqualTo(16);
  }

  @Test
  void aHopperMovesOnlyOneBottleIntoAStandSlot() {
    learn(3);
    ItemRef stack = potion("strength");
    stack.setMaxStackSize(16);
    stack.setAmount(5);
    FakeInventory hopper = new FakeInventory();
    hopper.setItem(0, stack.copy());

    InventoryMoveItemEvent move = bench.adapt.post(new InventoryMoveItemEvent(hopper, InventoryKind.HOPPER, null, hopper,
        InventoryKind.BREWING, block, stack.copy(), true));

    assertThat(move.isCancelled()).isTrue();
    assertThat(stand.bottle(0).amount()).isEqualTo(1);
    assertThat(hopper.item(0).amount()).isEqualTo(4);
  }

  @Test
  void shiftClickingAStackIntoAStandMovesOne() {
    learn(3);
    ItemRef stack = potion("strength");
    stack.setMaxStackSize(16);
    stack.setAmount(6);
    bench.player.openContainer(block);

    InventoryClickEvent click = bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.BREWING,
        InventoryKind.PLAYER, 9, 14, SlotKind.CONTAINER, ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY, -1,
        stack, FakeItem.empty()));

    assertThat(click.isCancelled()).isTrue();
    assertThat(stand.bottle(0).amount()).isEqualTo(1);
    assertThat(click.currentItem().amount()).isEqualTo(5);
  }

  @Test
  void differentBrewsNeverMerge() {
    learn(3);

    List<ItemRef> results = brew(potion("strength"), potion("swiftness"));

    assertThat(results.get(0).isSimilar(results.get(1))).isFalse();
    assertThat(Brews.brewedBy(results.get(0), bench.player)).isTrue();
  }

  @Test
  void anOpenedQuarterDoseBottleStaysSizeOne() {
    learn(3);
    ItemRef bottle = potion("strength");
    Brews.stamp(bottle, bench.player.uuid());
    bench.player.inventory().setOffHand(bottle);
    BrewingDoses.Dose dose = BrewingDoses.find(bench.player);
    assertThat(dose).isNotNull();

    BrewingDoses.take(bench.player, dose);
    ItemRef opened = bench.player.inventory().offHand();

    assertThat(BrewingDoses.opened(opened)).isTrue();
    assertThat(vials.size(opened, 3)).isEqualTo(1);
    assertThat(vials.compact(opened, 3)).isFalse();
  }

  @Test
  void aFinishedBatchPlaysItsCue() {
    learn(1);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.COMPACT_VIALS);

    brew(potion("strength"));

    assertThat(cues).hasSize(1);
  }
}
