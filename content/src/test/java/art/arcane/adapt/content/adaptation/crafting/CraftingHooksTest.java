package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.MaxDurability;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.adaptation.crafting.upgraded.Unmaker;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks Crafting's adaptations expose to pair abilities: carried supply, backpacks, masterwork records, refunds. */
class CraftingHooksTest {
  private static final Id IRON = Id.minecraft("iron_ingot");
  private static final Id STICK = Id.minecraft("stick");

  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillCrafting.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void carriedSupplyTakesFromTheInventoryBeforeTheBackpacks() {
    player.inventory().setItem(0, new FakeItem(IRON, 3));
    player.inventory().setItem(1, pack(new FakeItem(IRON, 5)));

    int taken = CarriedSupply.take(player, (ItemRef item) -> item.type().equals(IRON), 6);

    assertThat(taken).isEqualTo(6);
    assertThat(player.inventory().item(0).isEmpty()).isTrue();
    assertThat(stored(player.inventory().item(1))).isEqualTo(2);
    assertThat(CarriedSupply.find(player, (ItemRef item) -> item.type().equals(IRON))).isNotNull();
    assertThat(CarriedSupply.find(player, (ItemRef item) -> item.type().equals(STICK))).isNull();
  }

  @Test
  void backpackViewsReadAndTakeButNeverFill() {
    player.inventory().setItem(4, pack(new FakeItem(IRON, 5)));

    List<InventoryRef> carried = CraftingBackpacks.carried(player);

    assertThat(carried).hasSize(1);
    InventoryRef view = carried.getFirst();
    assertThat(view.item(0).amount()).isEqualTo(5);
    assertThat(view.addItem(new FakeItem(STICK, 2))).hasSize(1);
    view.setItem(0, new FakeItem(IRON, 10));
    assertThat(view.item(0).amount()).isEqualTo(5);
    assertThat(view.removeItem(IRON, 2)).isEqualTo(2);
    assertThat(stored(player.inventory().item(4))).isEqualTo(3);
    assertThat(CraftingBackpacks.pull(player, IRON, 2)).isEqualTo(2);
    assertThat(CraftingBackpacks.takeOne(player, (ItemRef item) -> item.type().equals(IRON)).amount()).isEqualTo(1);
    assertThat(CraftingBackpacks.takeOne(player, (ItemRef item) -> item.type().equals(IRON))).isNull();
  }

  @Test
  void aGearResultCarriesItsCrafterOnlyWhenTheCrafterHasCrafting() {
    ItemRef plain = prepare(FakeItem.tool("iron_pickaxe", 250)).result();
    assertThat(CraftingMasterwork.crafter(plain)).isNull();

    learn(masterwork(), 1);
    ItemRef stamped = prepare(FakeItem.tool("iron_pickaxe", 250)).result();

    assertThat(CraftingMasterwork.crafter(stamped)).isEqualTo(player.uuid());
    assertThat(CraftingMasterwork.crafter(prepare(FakeItem.of("stick")).result())).isNull();
  }

  @Test
  void aSmithingResultCarriesItsCrafter() {
    learn(masterwork(), 1);

    PrepareResultEvent smithed = adapt.post(new PrepareResultEvent(player, InventoryKind.SMITHING,
        List.of(FakeItem.empty(), FakeItem.empty(), FakeItem.empty()), FakeItem.tool("netherite_chestplate", 592)));

    assertThat(CraftingMasterwork.crafter(smithed.result())).isEqualTo(player.uuid());
  }

  @Test
  void rollCraftForgesOnceAndRecordsMakerAndReserve() {
    CraftingMasterwork masterwork = masterwork();
    certainRolls(masterwork);
    learn(masterwork, 1);
    ItemRef pick = FakeItem.tool("iron_pickaxe", 250);

    assertThat(masterwork.rollCraft(player, pick)).isTrue();
    assertThat(masterwork.rollCraft(player, pick)).isFalse();
    assertThat(masterwork.rollCraft(player, FakeItem.of("stick"))).isFalse();

    int bonus = CraftingMasterwork.bonusDurability(pick);
    assertThat(bonus).isPositive();
    assertThat(CraftingMasterwork.bonus(pick)).isNotNull();
    assertThat(CraftingMasterwork.maker(pick)).isEqualTo(player.uuid());
    assertThat(CraftingMasterwork.reserve(pick)).isEqualTo(bonus);
    assertThat(CraftingMasterwork.spendReserve(pick, 1)).isTrue();
    assertThat(CraftingMasterwork.reserve(pick)).isEqualTo(bonus - 1);
    assertThat(CraftingMasterwork.spendReserve(pick, bonus)).isFalse();
    assertThat(CraftingMasterwork.reserve(pick)).isEqualTo(bonus - 1);
  }

  @Test
  void aBiasFloorLiftsTheReforgeRollToTheTopOfItsRange() {
    CraftingMasterwork masterwork = masterwork();
    learn(masterwork, 3);
    ItemRef gear = FakeItem.tool("diamond_pickaxe", 1561);

    ItemRef low = masterwork.reforge(player, gear, CraftingMasterwork.ReforgeLock.NONE, () -> 0.99D);
    ItemRef top = masterwork.reforge(player, gear, CraftingMasterwork.ReforgeLock.NONE, () -> 0.99D,
        new CraftingMasterwork.Bias(1D, false));
    ItemRef plainTop = masterwork.reforge(player, gear, CraftingMasterwork.ReforgeLock.NONE, () -> 1D);

    assertThat(MaxDurability.of(top)).isEqualTo(MaxDurability.of(plainTop));
    assertThat(MaxDurability.of(top)).isGreaterThanOrEqualTo(MaxDurability.of(low));
    assertThat(CraftingMasterwork.maker(top)).isEqualTo(player.uuid());
    assertThat(new CraftingMasterwork.Bias(0.2D, false).and(new CraftingMasterwork.Bias(0.5D, true)))
        .isEqualTo(new CraftingMasterwork.Bias(0.5D, true));
  }

  @Test
  void thriftyHandsRollsOneRefundOnRequest() {
    CraftingThriftyHands thrifty = adaptation(CraftingThriftyHands.class);
    assertThat(thrifty.rollRefund(player, IRON)).isFalse();
    thrifty.getConfig().refundChanceBase = 1D;
    thrifty.getConfig().refundChanceMax = 1D;
    learn(thrifty, 1);
    ItemRef whetstone = FakeItem.of("flint");
    whetstone.setDisplayName("Whetstone");

    assertThat(thrifty.rollRefund(player, IRON)).isTrue();
    assertThat(CraftingThriftyHands.returnOne(player, whetstone)).isTrue();

    assertThat(player.inventory().contains(IRON, 1)).isTrue();
    assertThat(player.inventory().containsAtLeast(whetstone, 1)).isTrue();
  }

  @Test
  void aRefusedResultGetsNoThriftyRefund() {
    CraftingThriftyHands thrifty = adaptation(CraftingThriftyHands.class);
    thrifty.getConfig().refundChanceBase = 1D;
    thrifty.getConfig().refundChanceMax = 1D;
    learn(thrifty, 1);
    Subscription refused = GrandArtisan.noRefund((ItemRef result) -> result.type().equals(STICK));

    assertThat(GrandArtisan.refundRefused(FakeItem.of("stick"))).isTrue();
    assertThat(GrandArtisan.refundRefused(FakeItem.of("torch"))).isFalse();
    refused.cancel();
    assertThat(GrandArtisan.refundRefused(FakeItem.of("stick"))).isFalse();
  }

  @Test
  void unmakerRefusalsAndTakeoversStopADeconstruction() {
    List<ItemRef> seen = new ArrayList<>();
    Subscription denied = Unmaker.deny((ItemRef item) -> item.type().equals(STICK));
    Subscription takeover = Unmaker.onDeconstruct((p, item) -> seen.add(item) && item.type().equals(IRON));

    assertThat(Unmaker.intercepted(player, FakeItem.of("stick"))).isTrue();
    assertThat(Unmaker.intercepted(player, new FakeItem(IRON, 1))).isTrue();
    assertThat(Unmaker.intercepted(player, FakeItem.of("torch"))).isFalse();
    assertThat(seen).extracting(ItemRef::type).containsExactly(IRON, Id.minecraft("torch"));

    denied.cancel();
    takeover.cancel();
    assertThat(Unmaker.intercepted(player, FakeItem.of("stick"))).isFalse();
  }

  @Test
  void unmakerPartsAreNullForARefusedOrPartlessBlock() {
    Subscription denied = Unmaker.deny((ItemRef item) -> item.type().equals(Id.minecraft("stone")));
    try {
      assertThat(Unmaker.parts(player.world().blockAt(0, 0, 0).state())).isNull();
    } finally {
      denied.cancel();
    }
  }

  private PrepareItemCraftEvent prepare(ItemRef result) {
    return adapt.post(new PrepareItemCraftEvent(player, List.of(), Id.minecraft("test"), CraftItemEvent.RecipeKind.SHAPED,
        false, result));
  }

  private static void certainRolls(CraftingMasterwork masterwork) {
    masterwork.getConfig().rollChanceBase = 1D;
    masterwork.getConfig().rollChanceMax = 1D;
  }

  private CraftingMasterwork masterwork() {
    return adaptation(CraftingMasterwork.class);
  }

  private <A> A adaptation(Class<A> type) {
    return registry.getSkill("crafting").getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
  }

  private void learn(Adaptation<?> adaptation, int level) {
    profile.getData().getSkillLine("crafting").setAdaptation(adaptation, level);
  }

  private static ItemRef pack(ItemRef stored) {
    ItemRef pack = BackpackItem.create(BackpackItem.Data.of("pack", BackpackItem.Mode.SLOTS, 9, stored.amount()));
    ItemRef[] contents = new ItemRef[9];
    contents[0] = stored;
    BackpackItem.writeContents(pack, contents);
    return pack;
  }

  private static int stored(ItemRef pack) {
    int total = 0;
    for (ItemRef item : BackpackItem.readContents(pack)) {
      if (item != null) {
        total += item.amount();
      }
    }
    return total;
  }
}
