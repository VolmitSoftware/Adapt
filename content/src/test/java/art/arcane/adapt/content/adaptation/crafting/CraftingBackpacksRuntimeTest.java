package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.api.viewer.MenuPort;
import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedDisarm;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/** An open backpack window is the only copy of its contents until it closes, on every path that ends it. */
class CraftingBackpacksRuntimeTest {
  private static final Id DIAMOND = Id.minecraft("diamond");
  private static final Id IRON = Id.minecraft("iron_ingot");
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private final Menus menus = new Menus();
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer runtime;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Packer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillCrafting.class, SkillArchitect.class, SkillUnarmed.class));
    runtime = adapt.join(player);
    runtime.getData().getSkillLine("crafting").setAdaptation(backpacks(), 1);
    player.onCloseInventory(menus::close);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MenuPort.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aDoubleClickInYourOwnRowsCannotGatherTheBundleViewsShownStacks() {
    player.holding(backpack(BackpackItem.Mode.BUNDLE, new FakeItem(DIAMOND, 64)));
    player.inventory().setItem(3, new FakeItem(DIAMOND, 1));
    open();
    int viewSize = menus.view.size();

    InventoryClickEvent collect = adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.PLAYER, 3,
        viewSize + 30, SlotKind.CONTAINER, ClickKind.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR, -1,
        new FakeItem(DIAMOND, 1), FakeItem.empty()));

    assertThat(collect.isCancelled()).isTrue();
  }

  @Test
  void aNumberKeyOnABundleViewDepositsTheHotbarStackLikeAClick() {
    player.holding(backpack(BackpackItem.Mode.BUNDLE, new FakeItem(DIAMOND, 1)));
    player.inventory().setItem(4, new FakeItem(IRON, 32));
    open();

    InventoryClickEvent press = adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.CHEST, 1, 1,
        SlotKind.CONTAINER, ClickKind.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, 4, menus.view.inventory().item(1),
        FakeItem.empty()));
    player.closeInventory();

    assertThat(press.isCancelled()).isTrue();
    assertThat(carriedLoose(IRON)).isZero();
    assertThat(carriedLoose(DIAMOND)).isZero();
    assertThat(stored(player.inventory().mainHand(), IRON)).isEqualTo(32);
    assertThat(stored(player.inventory().mainHand(), DIAMOND)).isEqualTo(1);
  }

  @Test
  void aNumberKeyOverAShownStackNeverSwapsTheCopyOut() {
    player.holding(backpack(BackpackItem.Mode.BUNDLE, new FakeItem(DIAMOND, 64)));
    player.inventory().setItem(4, new FakeItem(IRON, 32));
    open();

    adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.CHEST, 0, 0, SlotKind.CONTAINER,
        ClickKind.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, 4, menus.view.inventory().item(0), FakeItem.empty()));
    player.closeInventory();

    assertThat(carriedLoose(DIAMOND)).isZero();
    assertThat(stored(player.inventory().mainHand(), DIAMOND)).isEqualTo(64);
    assertThat(stored(player.inventory().mainHand(), IRON)).isEqualTo(32);
  }

  @Test
  void aSwapHandsOnABundleViewDepositsTheOffhandStackLikeAClick() {
    player.holding(backpack(BackpackItem.Mode.BUNDLE, new FakeItem(DIAMOND, 1)));
    player.inventory().setOffHand(new FakeItem(IRON, 32));
    open();

    InventoryClickEvent swap = adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.CHEST, 0, 0,
        SlotKind.CONTAINER, ClickKind.SWAP_OFFHAND, InventoryAction.HOTBAR_SWAP, -1, menus.view.inventory().item(0),
        FakeItem.empty()));
    player.closeInventory();

    assertThat(swap.isCancelled()).isTrue();
    assertThat(player.inventory().offHand().isEmpty()).isTrue();
    assertThat(carriedLoose(DIAMOND)).isZero();
    assertThat(stored(player.inventory().mainHand(), IRON)).isEqualTo(32);
    assertThat(stored(player.inventory().mainHand(), DIAMOND)).isEqualTo(1);
  }

  @Test
  void aFullBundleViewLeavesTheHotbarStackWithThePlayer() {
    ItemRef[] full = new ItemRef[9];
    for (int index = 0; index < full.length; index++) {
      full[index] = new FakeItem(DIAMOND, 64);
    }
    ItemRef pack = BackpackItem.create(BackpackItem.Data.of("pack", BackpackItem.Mode.BUNDLE, 9, 576));
    BackpackItem.writeContents(pack, full);
    player.holding(pack);
    player.inventory().setItem(4, new FakeItem(IRON, 32));
    open();

    adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.CHEST, 1, 1, SlotKind.CONTAINER,
        ClickKind.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, 4, menus.view.inventory().item(1), FakeItem.empty()));
    player.closeInventory();

    assertThat(player.inventory().item(4).amount()).isEqualTo(32);
    assertThat(stored(player.inventory().mainHand(), IRON)).isZero();
    assertThat(stored(player.inventory().mainHand(), DIAMOND)).isEqualTo(576);
  }

  @Test
  void aRightClickOnAChestWithABackpackInHandOpensTheChestNotTheBackpack() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));

    PlayerInteractEvent click = rightClickBlock("chest");

    assertThat(click.isCancelled()).isFalse();
    assertThat(click.useBlock()).isNotEqualTo(UseResult.DENY);
    assertThat(menus.view).isNull();
  }

  @Test
  void aRightClickOnPlainStoneWithABackpackInHandStillOpensTheBackpack() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));

    PlayerInteractEvent click = rightClickBlock("stone");

    assertThat(click.isCancelled()).isTrue();
    assertThat(menus.view).isNotNull();
  }

  @Test
  void aSupplyLinePullLeavesAnOpenBackpackAlone() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(STONE, 64)));
    open();
    ArchitectSupplyLine supply = (ArchitectSupplyLine) AdaptApi.content().adaptation(ArchitectSupplyLine.ID).orElseThrow();

    ItemRef pulled = supply.pullFromContainers(player, new FakeItem(STONE, 1));

    assertThat(pulled).isNull();
    assertThat(supply.carried(player, new FakeItem(STONE, 1))).isZero();
    player.closeInventory();
    assertThat(stored(player.inventory().mainHand(), STONE)).isEqualTo(64);
    assertThat(supply.pullFromContainers(player, new FakeItem(STONE, 1))).isNotNull();
    assertThat(stored(player.inventory().mainHand(), STONE)).isZero();
  }

  @Test
  void aSlotBackpackOpensAsItsStorageWindowEvenWhereARegisteredMenuExists() {
    Port port = new Port();
    AdaptPorts.install(MenuPort.class, port);
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));

    open();

    assertThat(port.opened).isFalse();
    assertThat(menus.view).isNotNull();
    assertThat(menus.view.size()).isEqualTo(9);
    assertThat(menus.view.inventory().item(0).type()).isEqualTo(DIAMOND);
  }

  @Test
  void aClientThatDrawsSkinsSeesTheSlotBackpacksCountFollowEveryChange() {
    menus.skins = true;
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    assertThat(menus.skin.note()).isEqualTo("1/9");

    menus.view.inventory().setItem(1, new FakeItem(IRON, 32));
    clickView(1);

    assertThat(menus.view.reskins).isNotEmpty();
    assertThat(menus.view.reskins.getLast().note()).isEqualTo("2/9");
    assertThat(menus.view.reskins.getLast().cells()).hasSize(9);
  }

  @Test
  void aClientWithoutLiveSkinsGetsTheFixedSkinWithItsCountOnEveryChange() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    assertThat(menus.skin.cells()).isEqualTo(CraftingBackpacks.skin(BackpackItem.Mode.SLOTS, 9, BackpackItem.BundleLayout.fixed(9), "").cells());
    assertThat(menus.skin.note()).isEqualTo("1/9");

    menus.view.inventory().setItem(1, new FakeItem(IRON, 32));
    clickView(1);

    assertThat(menus.view.reskins.getLast().note()).isEqualTo("2/9");
    assertThat(menus.view.reskins.getLast().cells()).isEqualTo(CraftingBackpacks.skin(BackpackItem.Mode.SLOTS, 9, BackpackItem.BundleLayout.fixed(9), "").cells());
  }

  @Test
  void aClientThatDrawsSkinsSeesTheBundleViewGrowAndShrinkWhileItStaysOpen() {
    menus.skins = true;
    player.holding(backpack(BackpackItem.Mode.BUNDLE, new FakeItem(DIAMOND, 1)));
    open();
    assertThat(menus.view.size()).isEqualTo(54);
    assertThat(shownRows(menus.skin)).isEqualTo(1);
    assertThat(menus.skin.note()).isEqualTo("1/576");

    for (int index = 0; index < 9; index++) {
      shiftIn(new FakeItem(Id.minecraft("test_item_" + index), 1));
    }

    assertThat(shownRows(menus.view.reskins.getLast())).isEqualTo(2);
    assertThat(menus.view.reskins.getLast().note()).isEqualTo("10/576");
    assertThat(menus.view.inventory().item(9).type()).isEqualTo(Id.minecraft("test_item_8"));

    for (int index = 0; index < 9; index++) {
      clickView(0);
    }

    assertThat(shownRows(menus.view.reskins.getLast())).isEqualTo(1);
    assertThat(menus.view.reskins.getLast().note()).isEqualTo("1/576");
  }

  @Test
  void aVanillaClientsBundleViewKeepsTheSizeItOpenedWith() {
    player.holding(backpack(BackpackItem.Mode.BUNDLE, new FakeItem(DIAMOND, 1)));
    open();
    int size = menus.view.size();

    for (int index = 0; index < 9; index++) {
      shiftIn(new FakeItem(Id.minecraft("test_item_" + index), 1));
    }

    assertThat(size).isEqualTo(BackpackItem.bundleViewSize(1));
    assertThat(menus.view.size()).isEqualTo(size);
    assertThat(menus.view.reskins.getLast().cells()).hasSize(size);
    assertThat(menus.view.reskins.getLast().note()).isEqualTo("10/576");
  }

  @Test
  void dyingWithAnOpenBackpackWindowWritesItIntoTheDroppedBackpack() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    menus.view.inventory().clear(0);
    menus.view.inventory().setItem(1, new FakeItem(IRON, 32));
    ItemRef dropped = player.inventory().mainHand();
    player.inventory().clear(player.inventory().heldSlot());
    List<ItemRef> drops = new ArrayList<>(List.of(dropped, new FakeItem(DIAMOND, 64)));

    die(drops);

    assertThat(stored(dropped, IRON)).isEqualTo(32);
    assertThat(stored(dropped, DIAMOND)).isZero();
    assertThat(carriedLoose(IRON)).isZero();
  }

  @Test
  void stacksOverTheCeilingInASlotWindowComeBackOnce() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    backpacks().getConfig().maxStoredBytes = 1;

    clickView(0);
    clickView(0);
    player.closeInventory();

    assertThat(carriedLoose(DIAMOND)).isEqualTo(64);
    assertThat(stored(player.inventory().mainHand(), DIAMOND)).isZero();
  }

  @Test
  void stacksOverTheCeilingInABundleWindowComeBackOnce() {
    ItemRef pack = BackpackItem.create(BackpackItem.Data.of("pack", BackpackItem.Mode.BUNDLE, 9, 96));
    BackpackItem.writeContents(pack, new ItemRef[]{new FakeItem(DIAMOND, 64), new FakeItem(IRON, 32)});
    player.holding(pack);
    open();
    backpacks().getConfig().maxStoredBytes = 1;

    clickView(0);
    clickView(0);
    player.closeInventory();

    assertThat(carriedLoose(DIAMOND)).isEqualTo(64);
    assertThat(carriedLoose(IRON)).isEqualTo(32);
    assertThat(stored(player.inventory().mainHand(), IRON)).isZero();
  }

  @Test
  void aBackpackTakenFromTheHandWhileOpenIsNotPaidOutAgainOnClose() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    ItemRef taken = player.inventory().mainHand().copy();
    player.inventory().clear(player.inventory().heldSlot());

    player.closeInventory();

    assertThat(carriedLoose(DIAMOND) + stored(taken, DIAMOND)).isEqualTo(64);
  }

  @Test
  void aBundleBackpackTakenFromTheHandWhileOpenIsNotPaidOutAgainOnClose() {
    player.holding(backpack(BackpackItem.Mode.BUNDLE, new FakeItem(DIAMOND, 64)));
    open();
    ItemRef taken = player.inventory().mainHand().copy();
    player.inventory().clear(player.inventory().heldSlot());

    player.closeInventory();

    assertThat(carriedLoose(DIAMOND) + stored(taken, DIAMOND)).isEqualTo(64);
  }

  @Test
  void theWindowOfABackpackTakenFromTheHandRefusesClicksAndCloses() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    player.inventory().clear(player.inventory().heldSlot());

    InventoryClickEvent take = adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.CHEST, 0, 0,
        SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, menus.view.inventory().item(0),
        FakeItem.empty()));
    adapt.platform().scheduler().advance(2);

    assertThat(take.isCancelled()).isTrue();
    assertThat(menus.view).isNull();
    assertThat(carriedLoose(DIAMOND)).isZero();
  }

  @Test
  void whatTheWindowHeldPastItsLastSaveComesBackWhenTheBackpackLeavesTheHand() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    ItemRef taken = player.inventory().mainHand().copy();
    menus.view.inventory().setItem(1, new FakeItem(IRON, 32));
    player.inventory().clear(player.inventory().heldSlot());

    player.closeInventory();

    assertThat(carriedLoose(IRON)).isEqualTo(32);
    assertThat(carriedLoose(DIAMOND)).isZero();
    assertThat(stored(taken, DIAMOND)).isEqualTo(64);
  }

  @Test
  void disarmLeavesABackpackWhoseWindowIsOpen() throws ReflectiveOperationException {
    FakePlayer brawler = adapt.platform().player("Brawler", 1.5D, 61D, 0.5D);
    AdaptPlayer fighter = adapt.join(brawler);
    UnarmedDisarm disarm = (UnarmedDisarm) AdaptApi.content().adaptation(Id.adapt("unarmed/disarm")).orElseThrow();
    fighter.getData().getSkillLine("unarmed").setAdaptation(disarm, disarm.getMaxLevel());
    Object config = ((Adaptation<?>) disarm).getConfig();
    Field chance = config.getClass().getDeclaredField("chanceBase");
    chance.setAccessible(true);
    chance.setDouble(config, 1D);
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();

    adapt.post(new EntityDamageByEntityEvent(player, brawler, brawler, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, null));

    assertThat(BackpackItem.isBackpack(player.inventory().mainHand())).isTrue();
    assertThat(adapt.platform().world().items()).isEmpty();
  }

  @Test
  void aBackpackWindowReplacedByAnotherStoreAndThenClosedAgainWritesOnce() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    View pack = menus.view;
    pack.inventory().setItem(1, new FakeItem(IRON, 32));

    menus.openStorage(player, "other", 9, (StorageView closed) -> {
    });
    pack.onClose().accept(pack);
    pack.inventory().clear(1);
    pack.onClose().accept(pack);

    assertThat(stored(player.inventory().mainHand(), IRON)).isEqualTo(32);
    assertThat(stored(player.inventory().mainHand(), DIAMOND)).isEqualTo(64);
    assertThat(carriedLoose(IRON) + carriedLoose(DIAMOND)).isZero();
    assertThat(CraftingBackpacks.isOpen(player.inventory().mainHand())).isFalse();
  }

  /** The platform half, a 9-slot window found while open and reporting its close on Spigot, is BukkitStorageViewTest. */
  @Test
  void clickAndShiftClickDepositsAreSavedOnTheReportedCloseAndShownWhenTheBackpackOpensAgain()
      throws ReflectiveOperationException {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    player.inventory().setItem(9, new FakeItem(STONE, 16));
    open();
    View first = menus.view;

    player.inventory().setCursor(new FakeItem(IRON, 32));
    InventoryClickEvent place = adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.CHEST, 1, 1,
        SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PLACE_ALL, -1, FakeItem.empty(), player.inventory().cursor()));
    first.inventory().setItem(1, player.inventory().cursor());
    player.inventory().setCursor(FakeItem.empty());
    ItemRef stone = player.inventory().item(9);
    InventoryClickEvent shift = adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.PLAYER, 9,
        first.size(), SlotKind.CONTAINER, ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY, -1, stone,
        FakeItem.empty()));
    first.inventory().setItem(2, stone.copy());
    player.inventory().clear(9);
    player.closeInventory();

    assertThat(place.isCancelled()).isFalse();
    assertThat(shift.isCancelled()).isFalse();
    assertThat(stored(player.inventory().mainHand(), IRON)).isEqualTo(32);
    assertThat(stored(player.inventory().mainHand(), STONE)).isEqualTo(16);
    assertThat(stored(player.inventory().mainHand(), DIAMOND)).isEqualTo(64);
    assertThat(carriedLoose(IRON) + carriedLoose(STONE)).isZero();
    assertThat(CraftingBackpacks.isOpen(player.inventory().mainHand())).isFalse();

    clearOpenCooldown();
    open();

    assertThat(menus.view).isNotNull().isNotSameAs(first);
    assertThat(menus.view.inventory().item(0).type()).isEqualTo(DIAMOND);
    assertThat(menus.view.inventory().item(1).type()).isEqualTo(IRON);
    assertThat(menus.view.inventory().item(1).amount()).isEqualTo(32);
    assertThat(menus.view.inventory().item(2).type()).isEqualTo(STONE);
    assertThat(menus.view.inventory().item(2).amount()).isEqualTo(16);
  }

  @Test
  void aBackpackMovedToAnotherSlotWhileOpenTakesTheWriteNotWhatNowSitsInItsSlot() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    menus.view.inventory().setItem(1, new FakeItem(IRON, 32));
    int held = player.inventory().heldSlot();
    ItemRef pack = player.inventory().mainHand();
    ItemRef stranger = BackpackItem.create(BackpackItem.Data.of("other", BackpackItem.Mode.SLOTS, 9, 0));
    player.inventory().setItem(20, pack);
    player.inventory().setItem(held, stranger);

    player.closeInventory();

    assertThat(stored(player.inventory().item(20), IRON)).isEqualTo(32);
    assertThat(stored(player.inventory().item(20), DIAMOND)).isEqualTo(64);
    assertThat(stored(player.inventory().item(held), IRON) + stored(player.inventory().item(held), DIAMOND)).isZero();
    assertThat(carriedLoose(IRON) + carriedLoose(DIAMOND)).isZero();
  }

  @Test
  void twoUsesInOneTickOpenOneWindowAndKeepTheFirst() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    View first = menus.view;
    first.inventory().setItem(1, new FakeItem(IRON, 32));

    open();
    player.closeInventory();

    assertThat(menus.view).isNull();
    assertThat(stored(player.inventory().mainHand(), IRON)).isEqualTo(32);
    assertThat(stored(player.inventory().mainHand(), DIAMOND)).isEqualTo(64);
    assertThat(carriedLoose(IRON) + carriedLoose(DIAMOND)).isZero();
  }

  @Test
  void aStackTakenAndTheBackpackMovedIntoAChestInOneTickIsNotDuplicated() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    take(0);
    ItemRef pack = player.inventory().mainHand();
    FakeContainer chest = new FakeContainer(9);
    chest.setItem(0, pack);
    player.inventory().clear(player.inventory().heldSlot());

    adapt.platform().scheduler().advance(2);

    assertThat(held(DIAMOND) + stored(pack, DIAMOND)).isEqualTo(64);
  }

  @Test
  void aStackTakenAndTheBackpackClearedWithoutAnEventInOneTickIsNotDuplicated() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    menus.view.inventory().setItem(1, new FakeItem(IRON, 32));
    take(0);
    ItemRef cleared = player.inventory().mainHand();
    player.inventory().clear(player.inventory().heldSlot());

    adapt.platform().scheduler().advance(2);

    assertThat(held(DIAMOND) + stored(cleared, DIAMOND)).isEqualTo(64);
    assertThat(held(IRON) + stored(cleared, IRON)).isEqualTo(32);
  }

  @Test
  void stacksGatheredOutOfTheWindowByADoubleClickAreNotDuplicatedWhenTheBackpackLeavesThatTick() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 32)));
    open();
    player.inventory().setCursor(new FakeItem(DIAMOND, 1));
    adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.PLAYER, 30, menus.view.size() + 30,
        SlotKind.CONTAINER, ClickKind.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR, -1, FakeItem.empty(),
        player.inventory().cursor()));
    menus.view.inventory().clear(0);
    player.inventory().setCursor(new FakeItem(DIAMOND, 33));
    ItemRef pack = player.inventory().mainHand();
    player.inventory().clear(player.inventory().heldSlot());

    adapt.platform().scheduler().advance(2);

    assertThat(held(DIAMOND) + stored(pack, DIAMOND)).isEqualTo(33);
  }

  @Test
  void aStackTakenInTheTickOfADeathIsNotAlsoInTheDroppedBackpack() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    take(0);
    ItemRef pack = player.inventory().mainHand();
    player.inventory().clear(player.inventory().heldSlot());

    die(new ArrayList<>(List.of(pack)));
    adapt.platform().scheduler().advance(2);

    assertThat(held(DIAMOND) + stored(pack, DIAMOND)).isEqualTo(64);
  }

  @Test
  void aStackTakenInTheTickOfAQuitIsNotAlsoInTheBackpack() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    take(0);

    adapt.post(new PlayerQuitEvent(player));
    adapt.platform().scheduler().advance(2);

    assertThat(menus.view).isNull();
    assertThat(held(DIAMOND) + stored(player.inventory().mainHand(), DIAMOND)).isEqualTo(64);
  }

  @Test
  void aStackTakenInTheTickOfAWorldChangeIsNotAlsoInTheBackpack() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    take(0);

    adapt.post(new PlayerChangedWorldEvent(player, adapt.platform().world()));
    adapt.platform().scheduler().advance(2);
    player.closeInventory();

    assertThat(held(DIAMOND) + stored(player.inventory().mainHand(), DIAMOND)).isEqualTo(64);
  }

  @Test
  void aCreativeCloneOfTheOpenBackpackIsRefused() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    int held = player.inventory().heldSlot();

    InventoryClickEvent clone = adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.PLAYER, held,
        menus.view.size() + 27 + held, SlotKind.QUICKBAR, ClickKind.MIDDLE, InventoryAction.CLONE_STACK, -1,
        player.inventory().mainHand(), FakeItem.empty()));

    assertThat(clone.isCancelled()).isTrue();
  }

  @Test
  void aStackTakenAndTheBackpackMovedToAnotherSlotInOneTickIsWrittenToTheMovedBackpack() {
    player.holding(backpack(BackpackItem.Mode.SLOTS, new FakeItem(DIAMOND, 64)));
    open();
    take(0);
    int held = player.inventory().heldSlot();
    ItemRef pack = player.inventory().mainHand();
    player.inventory().setItem(20, pack);
    player.inventory().clear(held);

    adapt.platform().scheduler().advance(2);
    player.closeInventory();

    assertThat(held(DIAMOND) + stored(player.inventory().item(20), DIAMOND)).isEqualTo(64);
  }

  @Test
  void aBackpackFilledPastTheCurrentSizeShowsAndGivesBackEveryStackAfterTheMasterworkAndLevelAreGone()
      throws ReflectiveOperationException {
    Id crafting = Id.adapt("crafting");
    EnginePlayerProfile profile = PlayerApi.directory().require(player);
    profile.skill(crafting).setLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel());
    assertThat(profile.masterwork(crafting).succeeded()).isTrue();
    backpacks().getConfig().slots = 27;
    player.holding(BackpackItem.create(BackpackItem.Data.of("pack", BackpackItem.Mode.SLOTS, 27, 0)));
    open();
    assertThat(menus.view.size()).isEqualTo(27);
    for (int slot = 0; slot < 27; slot++) {
      menus.view.inventory().setItem(slot, new FakeItem(IRON, slot + 1));
    }
    player.closeInventory();

    backpacks().getConfig().slots = 9;
    assertThat(profile.unmasterwork(crafting).succeeded()).isTrue();
    runtime.getData().getSkillLine("crafting").setAdaptation(backpacks(), 0);
    clearOpenCooldown();
    open();
    assertThat(menus.view).isNull();
    assertThat(stored(player.inventory().mainHand(), IRON)).isEqualTo(27 * 28 / 2);

    runtime.getData().getSkillLine("crafting").setAdaptation(backpacks(), 1);
    clearOpenCooldown();
    open();
    assertThat(menus.view.size()).isEqualTo(27);
    int taken = 0;
    for (int slot = 0; slot < 27; slot++) {
      assertThat(menus.view.inventory().item(slot).amount()).isEqualTo(slot + 1);
      take(slot);
      taken += player.inventory().cursor().amount();
      player.inventory().setCursor(FakeItem.empty());
    }
    player.closeInventory();

    assertThat(taken).isEqualTo(27 * 28 / 2);
    assertThat(stored(player.inventory().mainHand(), IRON)).isZero();
  }

  private void clearOpenCooldown() throws ReflectiveOperationException {
    Field cooldowns = CraftingBackpacks.class.getDeclaredField("openCd");
    cooldowns.setAccessible(true);
    ((Cooldowns) cooldowns.get(backpacks())).clear(player.uuid());
  }

  /** A left click picking up view slot {@code slot}, then the platform applying it, all within one tick. */
  private void take(int slot) {
    ItemRef shown = menus.view.inventory().item(slot);
    InventoryClickEvent click = adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.CHEST, slot,
        slot, SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, shown, FakeItem.empty()));
    assertThat(click.isCancelled()).isFalse();
    player.inventory().setCursor(shown.copy());
    menus.view.inventory().clear(slot);
  }

  private int held(Id type) {
    ItemRef cursor = player.inventory().cursor();
    return carriedLoose(type) + (cursor != null && type.equals(cursor.type()) ? cursor.amount() : 0);
  }

  private void shiftIn(ItemRef item) {
    int slot = 9;
    player.inventory().setItem(slot, item);
    adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.PLAYER, slot, menus.view.size() + slot,
        SlotKind.CONTAINER, ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY, -1, item, FakeItem.empty()));
    player.inventory().clear(slot);
    adapt.platform().scheduler().advance(2);
  }

  private static int shownRows(MenuSkin skin) {
    return SkinPlan.Window.chest(6).shown(skin).rows();
  }

  @Test
  void aClientWithTheModSeesTheStrapOfAFinishedBackpackPullTight() {
    CueClients clients = CueClients.install(adapt, player);

    adapt.post(new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1,
        FakeItem.of("bundle"), FakeItem.empty(), Id.adapt(CraftingBackpacks.CRAFT_RECIPE_KEY), CraftItemEvent.RecipeKind.SHAPED,
        List.of()));
    adapt.core().getFxDirector().onTick();

    assertThat(clients.cues(player)).containsOnlyOnce(TradeLooks.FRAME);
    assertThat(clients.shown(player)).isEmpty();
  }

  private void clickView(int slot) {
    ItemRef current = menus.view.inventory().item(slot);
    adapt.post(new InventoryClickEvent(player, InventoryKind.CHEST, InventoryKind.CHEST, slot, slot, SlotKind.CONTAINER,
        ClickKind.LEFT, InventoryAction.NOTHING, -1, current == null ? FakeItem.empty() : current, FakeItem.empty()));
    adapt.platform().scheduler().advance(2);
  }

  private void die(List<ItemRef> drops) {
    PlayerDeathEvent death = adapt.post(new PlayerDeathEvent(player, null, null, null, DamageCause.CUSTOM, drops, 0,
        false, false, 0, 0, 0));
    drops.clear();
    drops.addAll(death.drops());
  }

  private void open() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private PlayerInteractEvent rightClickBlock(String type) {
    adapt.platform().world().set(2, 60, 0, type);
    return adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), adapt.platform().world().blockAt(2, 60, 0), null, null, UseResult.DEFAULT,
        UseResult.DEFAULT));
  }

  private int carriedLoose(Id type) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && type.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  private static int stored(ItemRef backpack, Id type) {
    int count = 0;
    for (ItemRef item : BackpackItem.readContents(backpack)) {
      if (item != null && !item.isEmpty() && type.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  private static CraftingBackpacks backpacks() {
    return (CraftingBackpacks) AdaptApi.content().adaptation(CraftingBackpacks.ID).orElseThrow();
  }

  private static ItemRef backpack(BackpackItem.Mode mode, ItemRef stored) {
    ItemRef stack = BackpackItem.create(BackpackItem.Data.of("pack", mode, 9, stored.amount()));
    BackpackItem.writeContents(stack, new ItemRef[]{stored});
    return stack;
  }

  /** A platform with a registered menu, which a backpack never uses. */
  private static final class Port implements MenuPort {
    private boolean opened;

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public boolean open(PlayerRef viewer, Id menu, String title, List<ItemRef> contents, Consumer<List<ItemRef>> closed) {
      opened = true;
      return true;
    }
  }

  private static final class Menus implements HostMenus {
    private View view;
    private MenuSkin skin;
    private boolean skins;

    void close() {
      View closing = view;
      view = null;
      if (closing != null) {
        closing.onClose().accept(closing);
      }
    }

    @Override
    public MenuSession open(PlayerRef viewer, ChestMenu menu) {
      return null;
    }

    @Override
    public MenuSession current(PlayerRef viewer) {
      return null;
    }

    @Override
    public void closeAll() {
      view = null;
    }

    /** Opening over an open window closes it first, as Bukkit does. */
    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose) {
      close();
      view = new View(viewer, new FakeContainer(size), onClose);
      return view;
    }

    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, MenuSkin opened, Consumer<StorageView> onClose) {
      skin = opened;
      return openStorage(viewer, title, size, onClose);
    }

    @Override
    public boolean drawsSkins(PlayerRef viewer) {
      return skins;
    }

    @Override
    public StorageView currentStorage(PlayerRef viewer) {
      return view;
    }
  }

  private static final class View implements StorageView {
    private final PlayerRef viewer;
    private final InventoryRef inventory;
    private final Consumer<StorageView> onClose;
    private final List<MenuSkin> reskins = new ArrayList<>();

    private View(PlayerRef viewer, InventoryRef inventory, Consumer<StorageView> onClose) {
      this.viewer = viewer;
      this.inventory = inventory;
      this.onClose = onClose;
    }

    Consumer<StorageView> onClose() {
      return onClose;
    }

    @Override
    public PlayerRef viewer() {
      return viewer;
    }

    @Override
    public InventoryRef inventory() {
      return inventory;
    }

    @Override
    public int size() {
      return inventory.size();
    }

    @Override
    public boolean isOpen() {
      return true;
    }

    @Override
    public void close() {
    }

    @Override
    public void reskin(MenuSkin skin) {
      reskins.add(skin);
    }
  }
}
