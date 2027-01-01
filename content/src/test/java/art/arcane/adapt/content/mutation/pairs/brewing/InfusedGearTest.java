package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/** Brewing leading Crafting, first ability: Infused Gear crafts a brewed potion into armor, tools and weapons. */
class InfusedGearTest {
  private static final int MINUTE = 1200;

  @TempDir
  Path data;

  private SignatureBench bench;
  private InfusedGear gear;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillCrafting.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private boolean mutated;

  private void learn(int level) {
    if (mutated) {
      bench.kit.learn("brewing", "crafting", AbilitySlot.FIRST, level);
    } else {
      bench.ability("brewing", "crafting", AbilitySlot.FIRST, level);
      mutated = true;
    }
    gear = bench.handler("brewing", "crafting", AbilitySlot.FIRST, InfusedGear.class);
  }

  private ItemRef brewed(Id effect, int ticks, int amplifier) {
    return BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, EffectInstance.of(effect, ticks, amplifier));
  }

  private ItemRef prepare(Id recipe, ItemRef... matrix) {
    return bench.adapt.post(new PrepareItemCraftEvent(bench.player, grid(matrix), recipe, CraftItemEvent.RecipeKind.SHAPELESS,
        false, FakeItem.tool("chainmail_chestplate", 240))).result();
  }

  private ItemRef infuse(ItemRef piece, ItemRef... potions) {
    List<ItemRef> cells = new ArrayList<>(List.of(piece));
    cells.addAll(Arrays.asList(potions));
    return prepare(potions.length == 1 ? InfusedGear.ONE_BOTTLE : InfusedGear.TWO_BOTTLES, cells.toArray(new ItemRef[0]));
  }

  private static List<ItemRef> grid(ItemRef... matrix) {
    List<ItemRef> cells = new ArrayList<>(Arrays.asList(matrix));
    while (cells.size() < 9) {
      cells.add(FakeItem.empty());
    }
    return cells;
  }

  private static InfusedGear.Infusion infusion(ItemRef piece) {
    return InfusedGear.Infusion.read(piece.data().get(InfusedGear.INFUSION));
  }

  private static ItemRef chestplate() {
    return FakeItem.tool("iron_chestplate", 240);
  }

  @Test
  void craftStoresTheEffectItsAmplifierAndTenMinutesOfChargeAtLevelOne() {
    learn(1);

    ItemRef piece = infuse(chestplate(), brewed(BrewTestKit.STRENGTH, 3600, 1));

    InfusedGear.Infusion stored = infusion(piece);
    assertThat(stored.charges()).containsExactly(new InfusedGear.Charge(BrewTestKit.STRENGTH, 1, 10 * MINUTE));
    assertThat(stored.crafter()).isEqualTo(bench.player.uuid().toString());
    assertThat(String.join("|", piece.lore())).contains("Strength II");
  }

  @Test
  void aBottleAddsThirtyMinutesAtTheTopLevelWhateverItsBrewedLength() {
    learn(3);

    ItemRef piece = infuse(chestplate(), brewed(BrewTestKit.STRENGTH, 900, 0));

    assertThat(infusion(piece).charges().getFirst().ticks()).isEqualTo(30 * MINUTE);
  }

  @Test
  void wornArmorGivesTheEffectAndDrainsOneSecondOfChargeAPass() {
    learn(1);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, infuse(chestplate(), brewed(BrewTestKit.RESISTANCE, 1800, 1)));

    gear.wear(bench.player);

    EffectInstance resistance = bench.player.effect(BrewTestKit.RESISTANCE);
    assertThat(resistance.amplifier()).isEqualTo(1);
    assertThat(resistance.durationTicks()).isEqualTo(40);
    assertThat(infusion(bench.player.inventory().armor(EquipmentSlot.CHEST)).charges().getFirst().ticks())
        .isEqualTo(10 * MINUTE - 20);
  }

  @Test
  void theOnlinePassReachesWhoeverWearsAPiece() {
    learn(1);
    bench.player.inventory().setArmor(EquipmentSlot.HEAD, infuse(FakeItem.tool("iron_helmet", 165),
        brewed(BrewTestKit.WATER_BREATHING, 3600, 0)));

    gear.onTick();
    bench.advance(1);

    assertThat(bench.player.effect(BrewTestKit.WATER_BREATHING)).isNotNull();
  }

  @Test
  void toolsAreRefusedAtLevelOneAndTakeAnInfusionFromLevelTwo() {
    learn(1);
    assertThat(infuse(FakeItem.tool("iron_pickaxe", 250), brewed(BrewTestKit.HASTE, 3600, 1)).isEmpty()).isTrue();

    learn(2);
    ItemRef pickaxe = infuse(FakeItem.tool("iron_pickaxe", 250), brewed(BrewTestKit.HASTE, 3600, 1));
    bench.player.inventory().setMainHand(pickaxe);
    gear.wear(bench.player);

    assertThat(bench.player.effect(BrewTestKit.HASTE).amplifier()).isEqualTo(1);
  }

  @Test
  void harmfulAndInstantPotionsAreRefused() {
    learn(3);

    assertThat(infuse(chestplate(), brewed(BrewTestKit.POISON, 900, 0)).isEmpty()).isTrue();
    assertThat(infuse(chestplate(), brewed(BrewTestKit.INSTANT_HEALTH, 1, 1)).isEmpty()).isTrue();
  }

  @Test
  void aPotionSomeoneElseBrewedIsRefused() {
    learn(3);
    FakePlayer other = bench.platform.player("Other", 4.5D, SignatureBench.Y, 0.5D);

    ItemRef theirs = BrewTestKit.brewed(other, Potions.Type.REGULAR, EffectInstance.of(BrewTestKit.SPEED, 3600, 0));

    assertThat(infuse(chestplate(), theirs).isEmpty()).isTrue();
  }

  @Test
  void twoPiecesWithTheSameEffectGiveOnlyTheHighestAmplifier() {
    learn(1);
    bench.player.inventory().setArmor(EquipmentSlot.HEAD, infuse(FakeItem.tool("iron_helmet", 165),
        brewed(BrewTestKit.SPEED, 3600, 0)));
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, infuse(chestplate(), brewed(BrewTestKit.SPEED, 1800, 1)));

    gear.wear(bench.player);

    assertThat(bench.player.effects()).hasSize(1);
    assertThat(bench.player.effect(BrewTestKit.SPEED).amplifier()).isEqualTo(1);
  }

  @Test
  void chargeCapsAtTwoBottlesWorth() {
    learn(1);
    ItemRef both = infuse(chestplate(), brewed(BrewTestKit.SPEED, 3600, 0), brewed(BrewTestKit.SPEED, 3600, 0));
    assertThat(infusion(both).charges().getFirst().ticks()).isEqualTo(20 * MINUTE);

    assertThat(infuse(both, brewed(BrewTestKit.SPEED, 3600, 0)).isEmpty()).isTrue();
  }

  @Test
  void onlyTheTopLevelCarriesTwoDifferentEffects() {
    learn(2);
    assertThat(infuse(chestplate(), brewed(BrewTestKit.SPEED, 3600, 0), brewed(BrewTestKit.STRENGTH, 3600, 0)).isEmpty())
        .isTrue();

    learn(3);
    ItemRef dual = infuse(chestplate(), brewed(BrewTestKit.SPEED, 3600, 0), brewed(BrewTestKit.STRENGTH, 3600, 0));

    assertThat(infusion(dual).charges()).hasSize(2);
  }

  @Test
  void anInfusedEffectNeverCountsAsARunningBrew() {
    learn(1);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, infuse(chestplate(), brewed(BrewTestKit.STRENGTH, 3600, 0)));

    gear.wear(bench.player);

    assertThat(bench.player.effect(BrewTestKit.STRENGTH)).isNotNull();
    assertThat(Brews.runningBrews(bench.player)).isEmpty();
  }

  @Test
  void anotherPlayerWearingThePieceGetsTheEffect() {
    learn(1);
    ItemRef piece = infuse(chestplate(), brewed(BrewTestKit.REGENERATION, 900, 0));
    FakePlayer friend = bench.platform.player("Friend", 3.5D, SignatureBench.Y, 0.5D);
    friend.inventory().setArmor(EquipmentSlot.CHEST, piece);

    gear.wear(friend);

    assertThat(friend.effect(BrewTestKit.REGENERATION)).isNotNull();
  }

  @Test
  void aPassOverOrdinaryEquipmentOpensTheInventoryOnce() {
    learn(1);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, chestplate());
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    FakePlayer wearer = spy(bench.player);

    gear.wear(wearer);

    verify(wearer).inventory();
    assertThat(wearer.effects()).isEmpty();
  }

  @Test
  void theLastCrafterCanUnlearnWhileAnotherPlayerUsesTheirGear() {
    learn(2);
    FakePlayer friend = bench.platform.player("Friend", 3.5D, SignatureBench.Y, 0.5D);
    ItemRef armor = infuse(chestplate(), brewed(BrewTestKit.SPEED, 900, 1));
    ItemRef tool = infuse(FakeItem.tool("iron_pickaxe", 250), brewed(BrewTestKit.HASTE, 900, 0));
    friend.inventory().setMainHand(armor);
    learn(0);
    assertThat(gear.learnedCandidates(System.currentTimeMillis())).isEmpty();
    assertThat(gear.hasTickDemand()).isTrue();
    gear.onTick();
    assertThat(friend.effect(BrewTestKit.SPEED)).isNull();
    assertThat(infusion(friend.inventory().mainHand()).charges().getFirst().ticks()).isEqualTo(20 * MINUTE);

    friend.inventory().setArmor(EquipmentSlot.CHEST, armor);
    friend.inventory().setMainHand(tool);
    bench.platform.scheduler().foreign(friend);
    gear.onTick();
    assertThat(friend.effect(BrewTestKit.HASTE)).isNull();
    bench.advance(1);
    assertThat(friend.effect(BrewTestKit.HASTE)).isNotNull();
    assertThat(friend.effect(BrewTestKit.SPEED)).isNotNull();
    assertThat(infusion(friend.inventory().mainHand()).charges().getFirst().ticks()).isEqualTo(20 * MINUTE - 20);
    assertThat(infusion(friend.inventory().armor(EquipmentSlot.CHEST)).charges().getFirst().ticks())
        .isEqualTo(20 * MINUTE - 20);
    bench.platform.host().quit(friend);
  }

  @Test
  void aSwapOfTheSameMaterialIsSeenOnTheNextPassWithoutAnEvent() {
    learn(1);
    FakePlayer friend = bench.platform.player("Friend", 3.5D, SignatureBench.Y, 0.5D);
    ItemRef piece = infuse(chestplate(), brewed(BrewTestKit.SPEED, 3600, 0));
    friend.inventory().setArmor(EquipmentSlot.CHEST, chestplate());
    gear.onTick();
    assertThat(friend.effect(BrewTestKit.SPEED)).isNull();

    friend.inventory().setArmor(EquipmentSlot.CHEST, piece);
    gear.onTick();
    ItemRef worn = friend.inventory().armor(EquipmentSlot.CHEST);
    friend.inventory().setArmor(EquipmentSlot.CHEST, chestplate());
    gear.onTick();

    assertThat(friend.effect(BrewTestKit.SPEED)).isNotNull();
    assertThat(ticksLeft(worn)).isEqualTo(10 * MINUTE - 20);
    assertThat(friend.inventory().armor(EquipmentSlot.CHEST).data().has(InfusedGear.INFUSION)).isFalse();
  }

  @Test
  void armorDrainsOnlyForThePassesItIsWorn() {
    learn(1);
    PlayerInventoryRef inventory = bench.player.inventory();
    inventory.setArmor(EquipmentSlot.CHEST, infuse(chestplate(), brewed(BrewTestKit.SPEED, 3600, 0)));
    gear.onTick();

    inventory.setMainHand(inventory.armor(EquipmentSlot.CHEST));
    inventory.setArmor(EquipmentSlot.CHEST, FakeItem.empty());
    gear.onTick();
    assertThat(ticksLeft(inventory.mainHand())).isEqualTo(10 * MINUTE - 20);

    inventory.setArmor(EquipmentSlot.CHEST, inventory.mainHand());
    inventory.setMainHand(FakeItem.empty());
    gear.onTick();
    assertThat(ticksLeft(inventory.armor(EquipmentSlot.CHEST))).isEqualTo(10 * MINUTE - 40);
  }

  @Test
  void aWornAndAHeldPieceGiveTheirStrongestEffectOnceAPass() {
    learn(2);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, infuse(chestplate(), brewed(BrewTestKit.SPEED, 3600, 1)));
    bench.player.inventory().setMainHand(infuse(FakeItem.tool("iron_pickaxe", 250), brewed(BrewTestKit.SPEED, 3600, 0)));
    FakePlayer wearer = spy(bench.player);

    gear.wear(wearer);

    verify(wearer).addEffect(any());
    assertThat(wearer.effect(BrewTestKit.SPEED).amplifier()).isEqualTo(1);
    assertThat(ticksLeft(wearer.inventory().armor(EquipmentSlot.CHEST))).isEqualTo(20 * MINUTE - 20);
    assertThat(ticksLeft(wearer.inventory().mainHand())).isEqualTo(20 * MINUTE - 20);
  }

  @Test
  void aPassQueuedBeforeAReconnectLeavesTheOldPlayerAlone() {
    learn(1);
    ItemRef piece = infuse(chestplate(), brewed(BrewTestKit.SPEED, 3600, 0));
    FakePlayer before = bench.platform.player("Friend", 3.5D, SignatureBench.Y, 0.5D);
    before.inventory().setArmor(EquipmentSlot.CHEST, piece);
    bench.platform.scheduler().foreign(before);
    gear.onTick();
    bench.platform.host().quit(before);
    FakePlayer after = bench.platform.host().join(
        new FakePlayer(before, new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D)));
    after.inventory().setArmor(EquipmentSlot.CHEST, piece.copy());
    gear.onTick();

    bench.advance(1);

    assertThat(before.effect(BrewTestKit.SPEED)).isNull();
    assertThat(ticksLeft(before.inventory().armor(EquipmentSlot.CHEST))).isEqualTo(10 * MINUTE);
    assertThat(after.effect(BrewTestKit.SPEED)).isNotNull();
    assertThat(ticksLeft(after.inventory().armor(EquipmentSlot.CHEST))).isEqualTo(10 * MINUTE - 20);
  }

  @Test
  void onlyAPassedMinuteRewritesTheLoreAndTheGlint() {
    learn(1);
    ItemRef piece = infuse(chestplate(), brewed(BrewTestKit.SPEED, 3600, 0));
    ItemRef quiet = pass(piece);
    verify(quiet, never()).setLore(anyList());
    verify(quiet, never()).setGlintOverride(any());
    assertThat(quiet.lore()).isEqualTo(piece.lore());
    assertThat(ticksLeft(quiet)).isEqualTo(10 * MINUTE - 20);

    for (int second = 2; second < 60; second++) {
      gear.wear(bench.player);
    }
    ItemRef passed = pass(bench.player.inventory().armor(EquipmentSlot.CHEST));

    assertThat(ticksLeft(passed)).isEqualTo(9 * MINUTE);
    verify(passed).setLore(anyList());
    assertThat(passed.lore()).hasSameSizeAs(piece.lore()).isNotEqualTo(piece.lore());
  }

  /** Wears {@code piece} for one pass and returns the copy the pass drained. */
  private ItemRef pass(ItemRef piece) {
    ItemRef worn = spy(piece);
    ItemRef drained = spy(piece.copy());
    doReturn(drained).when(worn).copy();
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, worn);
    gear.wear(bench.player);
    return drained;
  }

  private static int ticksLeft(ItemRef piece) {
    return infusion(piece).charges().getFirst().ticks();
  }

  @Test
  void aSpentPieceTurnsPlain() {
    learn(1);
    ItemRef piece = infuse(chestplate(), brewed(BrewTestKit.SPEED, 3600, 0));
    for (int pass = 0; pass < 10 * 60; pass++) {
      bench.player.inventory().setArmor(EquipmentSlot.CHEST, piece);
      gear.wear(bench.player);
      piece = bench.player.inventory().armor(EquipmentSlot.CHEST);
    }

    assertThat(piece.data().has(InfusedGear.INFUSION)).isFalse();
    assertThat(String.join("|", piece.lore())).doesNotContain("Infused");
  }

  @Test
  void theCraftHandsOverThePieceAndPlaysItsCue() {
    learn(1);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.INFUSED_GEAR);

    CraftItemEvent craft = bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, FakeItem.tool("chainmail_chestplate", 240), FakeItem.empty(), InfusedGear.ONE_BOTTLE,
        CraftItemEvent.RecipeKind.SHAPELESS, grid(chestplate(), brewed(BrewTestKit.SPEED, 3600, 0))));

    assertThat(craft.isCancelled()).isFalse();
    assertThat(infusion(craft.currentItem())).isNotNull();
    assertThat(cues).hasSize(1);
  }

  @Test
  void withoutTheAbilityTheRecipeGivesNothing() {
    bench.kit.mutate("brewing", "crafting");

    assertThat(prepare(InfusedGear.ONE_BOTTLE, chestplate(), brewed(BrewTestKit.SPEED, 3600, 0)).isEmpty()).isTrue();
  }
}
