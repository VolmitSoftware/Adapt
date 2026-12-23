package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingArcaneSiphon;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingScripts;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Brewing, first ability: Ascendant Draught raises an enchantment past its maximum on carried gear. */
class AscendantDraughtTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final String RECIPE = "adapt:enchanting-ascendant-draught";

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    EnchantingScripts.unhook();
    bench.close();
  }

  private AscendantDraught learn(int level) {
    bench.ability("enchanting", "brewing", AbilitySlot.FIRST, level);
    return bench.handler("enchanting", "brewing", AbilitySlot.FIRST, AscendantDraught.class);
  }

  private BlockRef stand() {
    return bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
  }

  private static ItemRef awkward() {
    return art.arcane.adapt.api.item.Potions.vanilla(art.arcane.adapt.api.item.Potions.Type.REGULAR, Id.minecraft("awkward"));
  }

  /** Brews {@code book} onto three Awkward bottles in a stand and returns the stand. */
  private FakeBrewingStand brew(ItemRef book) {
    BlockRef block = stand();
    FakeBrewingStand inside = bench.world.brewingStand(block.pos());
    for (int slot = 0; slot < 3; slot++) {
      inside.setBottle(slot, awkward());
    }
    bench.adapt.post(new AdaptBrewCompleteEvent(block, RECIPE, bench.player.uuid(), 3, book));
    return inside;
  }

  private ItemRef draught(String enchant) {
    return brew(Moves.book(enchant, 1)).bottle(0);
  }

  private void drink(FakePlayer drinker, ItemRef potion) {
    bench.adapt.post(new PlayerItemConsumeEvent(drinker, potion, Hand.MAIN_HAND, null));
  }

  private void pulse(AscendantDraught ability) {
    ability.onTick();
    bench.advance(1);
  }

  private ItemRef sword(int sharpness) {
    return FakeItem.tool("diamond_sword", 1561).enchant("sharpness", sharpness);
  }

  private int held() {
    return bench.player.inventory().mainHand().enchantmentLevel(SHARPNESS);
  }

  @Test
  void aChangedBrewingTimeAndFuelCostApplyToTheNextBrew() {
    AscendantDraught ability = learn(1);
    ability.getConfig().brewingTicks = 60;
    ability.getConfig().fuelCost = 3;

    assertThat(ability.getBrewingRecipes()).singleElement().satisfies((BrewingRecipe recipe) -> {
      assertThat(recipe.brewingTicks()).isEqualTo(60);
      assertThat(recipe.fuelCost()).isEqualTo(3);
    });
    assertThat(brew(Moves.book("sharpness", 3)).bottle(0).hasGlint()).isTrue();
  }

  @Test
  void theBrewersDraughtRaisesMatchingCarriedItemsAtTheFirstLevel() {
    learn(1);
    FakeBrewingStand stand = brew(Moves.book("sharpness", 3));
    bench.player.inventory().setMainHand(sword(5));
    bench.player.setEquipment(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate").enchant("protection", 4));

    for (int slot = 0; slot < 3; slot++) {
      assertThat(stand.bottle(slot).hasGlint()).isTrue();
    }
    drink(bench.player, stand.bottle(0));

    assertThat(held()).isEqualTo(6);
    assertThat(bench.player.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(4);
  }

  @Test
  void theTopLevelGoesTwoPastTheMaximumFromAnyStartingLevel() {
    learn(3);
    bench.player.inventory().setMainHand(sword(3));
    bench.player.setEquipment(EquipmentSlot.FEET, FakeItem.of("iron_boots").enchant("protection", 2));
    bench.player.setEquipment(EquipmentSlot.HEAD, FakeItem.of("iron_helmet").enchant("protection", 4));

    drink(bench.player, draught("protection"));

    assertThat(bench.player.equipment(EquipmentSlot.FEET).enchantmentLevel(PROTECTION)).isEqualTo(7);
    assertThat(bench.player.equipment(EquipmentSlot.HEAD).enchantmentLevel(PROTECTION)).isEqualTo(7);
    assertThat(held()).isEqualTo(3);
  }

  @Test
  void aDraughtDrunkByAnotherPlayerDoesNothing() {
    learn(3);
    ItemRef draught = draught("sharpness");
    FakePlayer rival = bench.platform.player("Rival", 2.5D, SignatureBench.Y, 0.5D);
    rival.inventory().setMainHand(sword(5));

    drink(rival, draught);

    assertThat(rival.inventory().mainHand().enchantmentLevel(SHARPNESS)).isEqualTo(5);
    assertThat(EnchantingScripts.scripted(rival.inventory().mainHand())).isEmpty();
  }

  @Test
  void lootingAndFortuneBooksAreRefusedAsIngredients() {
    learn(1);
    BlockRef block = stand();
    bench.player.openContainer(block);
    for (String refused : List.of("looting", "fortune", "luck_of_the_sea")) {
      InventoryClickEvent click = bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.BREWING,
          InventoryKind.BREWING, 3, 3, SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PLACE_ALL, -1, FakeItem.empty(),
          Moves.book(refused, 3)));
      assertThat(click.isCancelled()).isTrue();
    }

    FakeBrewingStand stand = brew(Moves.book("looting", 3));

    assertThat(stand.bottle(0).hasGlint()).isFalse();
    assertThat(stand.ingredient().storedEnchantments()).containsKey(Id.minecraft("looting"));
  }

  @Test
  void aDroppedItemReadsItsVanillaLevel() {
    learn(1);
    bench.player.inventory().setMainHand(sword(5));
    drink(bench.player, draught("sharpness"));
    assertThat(held()).isEqualTo(6);

    FakeItemEntity dropped = bench.world.add(new FakeItemEntity(bench.player.location(), bench.player.inventory().mainHand().copy()));
    bench.adapt.post(new PlayerDropItemEvent(bench.player, dropped));

    assertThat(dropped.item().enchantmentLevel(SHARPNESS)).isEqualTo(5);
  }

  @Test
  void theDraughtSurvivesARelogAndItsExpiryRemovesTheLevels() throws InterruptedException {
    learn(1);
    bench.player.inventory().setMainHand(sword(5));
    drink(bench.player, draught("sharpness"));

    bench.restart();
    AscendantDraught after = bench.handler("enchanting", "brewing", AbilitySlot.FIRST, AscendantDraught.class);
    pulse(after);
    assertThat(held()).isEqualTo(6);

    after.getConfig().minutesByLevel = new double[]{0.0002D, 0.0002D, 0.0002D};
    drink(bench.player, draught("sharpness"));
    long until = System.currentTimeMillis() + 2_000L;
    while (System.currentTimeMillis() < until && held() != 5) {
      Thread.sleep(10L);
      pulse(after);
    }
    assertThat(held()).isEqualTo(5);
    assertThat(EnchantingScripts.scripted(bench.player.inventory().mainHand())).isEmpty();
  }

  @Test
  void anotherSourceAndTheDraughtTogetherStopTwoPastTheMaximum() {
    learn(3);
    Adaptation<?> other = AdaptCore.get().getAdaptServer().getSkillRegistry().getAdaptation(EnchantingArcaneSiphon.ID);
    bench.profile.getData().getSkillLine("enchanting").setAdaptation(other, 1);
    ItemRef forged = sword(5);
    assertThat(EnchantingScripts.add(forged, SHARPNESS, 1, EnchantingArcaneSiphon.ID, 1, bench.player.uuid(), 0L)).isTrue();
    bench.player.inventory().setMainHand(forged);
    EnchantingScripts.settle(bench.player);
    assertThat(held()).isEqualTo(6);

    drink(bench.player, draught("sharpness"));

    assertThat(held()).isEqualTo(7);
  }

  @Test
  void anAnvilResultDropsTheScriptLevels() {
    learn(3);
    bench.player.inventory().setMainHand(sword(5));
    drink(bench.player, draught("sharpness"));
    ItemRef raised = bench.player.inventory().mainHand().copy();
    assertThat(raised.enchantmentLevel(SHARPNESS)).isEqualTo(7);

    PrepareResultEvent anvil = bench.adapt.post(new PrepareResultEvent(bench.player, InventoryKind.ANVIL,
        List.of(raised, FakeItem.of("diamond")), raised.copy()));

    assertThat(anvil.result().enchantmentLevel(SHARPNESS)).isEqualTo(5);
  }

  @Test
  void aNewDraughtReplacesTheRunningOne() {
    learn(1);
    bench.player.inventory().setMainHand(sword(5));
    bench.player.setEquipment(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate").enchant("protection", 4));
    drink(bench.player, draught("sharpness"));
    assertThat(held()).isEqualTo(6);

    drink(bench.player, draught("protection"));

    assertThat(held()).isEqualTo(5);
    assertThat(bench.player.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(6);
  }
}
