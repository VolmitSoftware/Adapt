package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.AdaptCore;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityCostContext;
import art.arcane.adapt.api.ability.AbilityCostProvider;
import art.arcane.adapt.api.ability.AbilityQuote;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantOffer;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareItemEnchantEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerRespawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnchantingRuntimeTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id BINDING = Id.minecraft("binding_curse");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Enchanter", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillEnchanting.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertTrue(adapt.handlerFailures().isEmpty(), () -> String.valueOf(adapt.handlerFailures()));
  }

  @Test
  void committedEnchantRecordsSkillStats() {
    platform.world().set(3, 61, 3, "enchanting_table");
    adapt.post(new EnchantItemEvent(player, platform.world().blockAt(3, 61, 3), FakeItem.of("diamond_sword"), 2,
        Map.of(SHARPNESS, 3, Id.minecraft("looting"), 2), 30));

    assertEquals(1D, profile.getData().getStat("enchanted.items"));
    assertEquals(5D, profile.getData().getStat("enchanted.power"));
    assertEquals(1D, profile.getData().getStat("enchanting.high.level"));
    assertEquals(30D, profile.getData().getStat("enchanting.total.levels"));
  }

  @Test
  void xpReturnNeverRefundsMoreThanTheEnchantCost() {
    learn(EnchantingXPReturn.class, 7);
    platform.world().set(3, 61, 3, "enchanting_table");
    player.setLevel(1);

    adapt.post(new EnchantItemEvent(player, platform.world().blockAt(3, 61, 3), FakeItem.of("wooden_shovel"), 0,
        Map.of(Id.minecraft("efficiency"), 1), 1));

    assertEquals(List.of(7), platform.world().experience());
  }

  @Test
  void xpReturnPaysNothingInCreative() {
    learn(EnchantingXPReturn.class, 7);
    platform.world().set(3, 61, 3, "enchanting_table");
    player.setLevel(30);
    player.setGameMode(GameMode.CREATIVE);

    adapt.post(new EnchantItemEvent(player, platform.world().blockAt(3, 61, 3), FakeItem.of("diamond_sword"), 2,
        Map.of(SHARPNESS, 3), 30));

    assertTrue(platform.world().experience().isEmpty());
  }

  @Test
  void quickEnchantMovesBookEnchantsOntoTheClickedItem() {
    learn(EnchantingQuickEnchant.class, 7);
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(SHARPNESS, 3);
    InventoryClickEvent click = new InventoryClickEvent(player, InventoryKind.CRAFTING, InventoryKind.PLAYER, 0, 36,
        SlotKind.QUICKBAR, ClickKind.LEFT, InventoryAction.SWAP_WITH_CURSOR, -1, FakeItem.of("diamond_sword"), book);

    adapt.post(click);

    assertTrue(click.isCancelled());
    assertEquals(3, click.currentItem().enchantmentLevel(SHARPNESS));
    assertTrue(click.cursor().isEmpty());
    assertEquals(1D, profile.getData().getStat("enchanting.quick-enchant.books-applied"));
  }

  @Test
  void quickEnchantLeavesAMatchingLevelBookUnusedWithoutMasterwork() {
    learn(EnchantingQuickEnchant.class, 7);
    InventoryClickEvent click = matchingBookClick();

    adapt.post(click);

    assertEquals(3, click.currentItem().enchantmentLevel(SHARPNESS));
    assertEquals(3, click.cursor().storedEnchantments().get(SHARPNESS));
  }

  @Test
  void quickEnchantRaisesAMatchingLevelWhenMasterworked() {
    learn(EnchantingQuickEnchant.class, 7);
    profile.getData().addMasterwork(SkillEnchanting.ID);
    InventoryClickEvent click = matchingBookClick();

    adapt.post(click);

    assertEquals(4, click.currentItem().enchantmentLevel(SHARPNESS));
    assertTrue(click.cursor().isEmpty());
  }

  @Test
  void quickEnchantSaysSoWhenNothingOnTheBookFits() {
    learn(EnchantingQuickEnchant.class, 7);

    adapt.post(matchingBookClick());

    assertTrue(player.actionBars().stream().anyMatch((String bar) -> bar.contains("Nothing on this book fits")),
        () -> String.valueOf(player.actionBars()));
  }

  @Test
  void infusionTransferSaysSoWhenNothingOnTheSacrificeFits() {
    learn(EnchantingInfusionTransfer.class, 1);
    player.setLevel(30);

    InventoryClickEvent click = adapt.post(infusionClick(FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 3),
        FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 2)));

    assertTrue(click.isCancelled());
    assertTrue(player.actionBars().stream().anyMatch((String bar) -> bar.contains("Nothing on the sacrifice fits")),
        () -> String.valueOf(player.actionBars()));
  }

  @Test
  void infusionTransferNamesTheLevelsItNeeds() {
    learn(EnchantingInfusionTransfer.class, 1);
    player.setLevel(0);
    FakeItem base = FakeItem.tool("diamond_sword", 1561);

    adapt.post(infusionClick(base, FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 3)));

    assertFalse(base.enchantments().containsKey(SHARPNESS));
    assertTrue(player.actionBars().stream().anyMatch((String bar) -> bar.contains("Needs") && bar.contains("levels")),
        () -> String.valueOf(player.actionBars()));
  }

  @Test
  void infusionTransferLeavesARepairClickToTheAnvil() {
    learn(EnchantingInfusionTransfer.class, 1);
    player.setLevel(30);

    InventoryClickEvent click = adapt.post(infusionClick(FakeItem.tool("diamond_sword", 1561), FakeItem.of("diamond")));

    assertFalse(click.isCancelled());
    assertTrue(player.actionBars().isEmpty(), () -> String.valueOf(player.actionBars()));
  }

  private InventoryClickEvent infusionClick(ItemRef base, ItemRef sacrifice) {
    FakeInventory anvil = new FakeInventory();
    anvil.setItem(0, base);
    anvil.setItem(1, sacrifice);
    player.openMenu(anvil, null);
    return new InventoryClickEvent(player, InventoryKind.ANVIL, InventoryKind.ANVIL, 0, 0, SlotKind.CONTAINER,
        ClickKind.RIGHT, InventoryAction.PICKUP_HALF, -1, base, FakeItem.empty());
  }

  @Test
  void lapisReturnShowsItsRefundCooldown() {
    StatLines stats = new StatLines();

    adaptation(EnchantingLapisReturn.class).addStats(1, stats);

    assertTrue(stats.lines().stream().anyMatch((String line) -> line.contains("Refund Cooldown") && line.contains("20")),
        () -> String.valueOf(stats.lines()));
  }

  @Test
  void xpReturnShowsItsCooldown() {
    StatLines stats = new StatLines();

    adaptation(EnchantingXPReturn.class).addStats(1, stats);

    assertTrue(stats.lines().stream().anyMatch((String line) -> line.contains("Return Cooldown") && line.contains("30")),
        () -> String.valueOf(stats.lines()));
  }

  @Test
  void offerRerollNamesTheLapisItNeeds() {
    learn(EnchantingOfferReroll.class, 1);
    platform.world().set(3, 61, 3, "enchanting_table");
    player.setLevel(30);
    player.setSneaking(true);

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, FakeItem.empty(),
        platform.world().blockAt(3, 61, 3), null, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertTrue(player.actionBars().stream().anyMatch((String bar) -> bar.contains("lapis")),
        () -> String.valueOf(player.actionBars()));
  }

  @Test
  void tomeRebindingKeepsTheBookWhenASplitLacksTheLevels() {
    learn(EnchantingTomeRebinding.class, 1);
    profile.getData().addMasterwork(SkillEnchanting.ID);
    player.setLevel(0);
    player.setSneaking(true);
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(SHARPNESS, 3);
    book.setStoredEnchantment(Id.minecraft("unbreaking"), 2);
    FakeItemEntity dropped = platform.world().add(new FakeItemEntity(player.location(), book));

    PlayerDropItemEvent drop = adapt.post(new PlayerDropItemEvent(player, dropped));

    assertTrue(drop.isCancelled());
    assertTrue(player.actionBars().stream().anyMatch((String bar) -> bar.contains("Needs")),
        () -> String.valueOf(player.actionBars()));
  }

  @Test
  void soulLinkLinksAtAChippedAnvil() {
    learn(EnchantingSoulLink.class, 5);
    player.setLevel(30);
    player.setSneaking(true);
    player.inventory().setMainHand(FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5));
    platform.world().set(3, 61, 3, "chipped_anvil");

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), platform.world().blockAt(3, 61, 3), null, null, UseResult.DEFAULT,
        UseResult.DEFAULT));

    assertTrue(EnchantingSoulVault.linked(player.inventory().mainHand()));
  }

  @Test
  void soulLinkSaysWhyItCouldNotKeepTheItemAfterRespawn() {
    learn(EnchantingSoulLink.class, 5);
    player.setLevel(0);
    FakeItem marked = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5);
    EnchantingSoulVault.link(marked, "token-1");
    EnchantingSoulLink soulLink = (EnchantingSoulLink) adaptation(EnchantingSoulLink.class);
    soulLink.setStorage(player, "soul-link-token", "token-1");

    PlayerDeathEvent death = adapt.post(new PlayerDeathEvent(player, null, null, null, DamageCause.VOID,
        new ArrayList<>(List.of(marked)), 0, false, false, 0, 0, 0));
    adapt.post(new PlayerRespawnEvent(player, player.location(), false, false));
    platform.scheduler().advance(3);

    assertEquals(1, death.drops().size());
    assertTrue(player.actionBars().stream().anyMatch((String bar) -> bar.contains("Soul Link failed")),
        () -> String.valueOf(player.actionBars()));
  }

  private InventoryClickEvent matchingBookClick() {
    FakeItem sword = FakeItem.of("diamond_sword");
    sword.setEnchantment(SHARPNESS, 3);
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(SHARPNESS, 3);
    return new InventoryClickEvent(player, InventoryKind.CRAFTING, InventoryKind.PLAYER, 0, 36,
        SlotKind.QUICKBAR, ClickKind.LEFT, InventoryAction.SWAP_WITH_CURSOR, -1, sword, book);
  }

  @Test
  void curseCleansingTakesTheCursedInputAndReturnsACleanCopy() {
    learn(EnchantingCurseCleansing.class, 1);
    player.setSneaking(true);
    FakeInventory grindstone = new FakeInventory();
    FakeItem cursed = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5).enchant("binding_curse", 1);
    grindstone.setItem(0, cursed);
    player.openMenu(grindstone, null);
    InventoryClickEvent click = new InventoryClickEvent(player, InventoryKind.GRINDSTONE, InventoryKind.GRINDSTONE, 2, 2,
        SlotKind.RESULT, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, FakeItem.tool("diamond_sword", 1561), FakeItem.empty());

    adapt.post(click);

    assertTrue(click.isCancelled());
    assertTrue(grindstone.item(0) == null || grindstone.item(0).isEmpty());
    ItemRef returned = player.inventory().item(0);
    assertEquals(5, returned.enchantmentLevel(SHARPNESS));
    assertFalse(returned.enchantments().containsKey(BINDING));
    assertEquals(1D, profile.getData().getStat("enchanting.curse-cleansing.curses-removed"));
  }

  @Test
  void curseCleansingNeverLeavesTheCursedOriginalWhenItsCostIsWaived() {
    AbilityCostProvider free = new AbilityCostProvider() {
      @Override
      public AbilityQuote quote(AbilityCostContext context) {
        return AbilityQuote.waived("free");
      }
    };
    AdaptApi.abilities().registerCostProvider(free);
    learn(EnchantingCurseCleansing.class, 1);
    player.setSneaking(true);
    FakeInventory grindstone = new FakeInventory();
    grindstone.setItem(0, FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5).enchant("binding_curse", 1));
    player.openMenu(grindstone, null);
    try {
      adapt.post(new InventoryClickEvent(player, InventoryKind.GRINDSTONE, InventoryKind.GRINDSTONE, 2, 2,
          SlotKind.RESULT, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, FakeItem.tool("diamond_sword", 1561),
          FakeItem.empty()));
    } finally {
      AdaptApi.abilities().unregisterCostProvider(free);
    }

    List<ItemRef> swords = new ArrayList<>();
    for (ItemRef item : List.of(grindstone.item(0), player.inventory().item(0))) {
      if (item != null && item.type().equals(Id.minecraft("diamond_sword"))) {
        swords.add(item);
      }
    }
    assertEquals(1, swords.size());
    assertFalse(swords.getFirst().enchantments().containsKey(BINDING));
  }

  @Test
  void bookshelfAttunementGrantsTheBoostedOfferItShowedWhereOffersAreOnlyHints() {
    learn(EnchantingBookshelfAttunement.class, 5);
    platform.world().set(3, 61, 3, "enchanting_table");
    BlockRef table = platform.world().blockAt(3, 61, 3);
    List<EnchantOffer> offers = new ArrayList<>(List.of(new EnchantOffer(Id.minecraft("efficiency"), 1, 5),
        new EnchantOffer(Id.minecraft("unbreaking"), 1, 10), new EnchantOffer(Id.minecraft("efficiency"), 2, 15)));
    adapt.post(new PrepareItemEnchantEvent(player, table, FakeItem.of("iron_pickaxe"), 0, offers));
    EnchantOffer shown = offers.get(2);

    EnchantItemEvent taken = adapt.post(new EnchantItemEvent(player, table, FakeItem.of("iron_pickaxe"), 2,
        Map.of(Id.minecraft("fortune"), 1), shown.cost()));

    assertEquals(shown.level(), taken.enchantsToAdd().get(Id.minecraft("efficiency")));
  }

  @Test
  void bookshelfAttunementCountsTheMasterworkBonusLevel() {
    EnchantingBookshelfAttunement attunement = (EnchantingBookshelfAttunement) adaptation(EnchantingBookshelfAttunement.class);
    attunement.getConfig().masterworkShelves = 0;
    learn(EnchantingBookshelfAttunement.class, attunement.getMaxLevel());
    platform.world().set(3, 61, 3, "enchanting_table");
    BlockRef table = platform.world().blockAt(3, 61, 3);
    int learned = attunedCost(table);

    profile.getData().addMasterwork(SkillEnchanting.ID);

    assertTrue(attunedCost(table) > learned);
  }

  private int attunedCost(BlockRef table) {
    List<EnchantOffer> offers = new ArrayList<>(List.of(new EnchantOffer(Id.minecraft("efficiency"), 1, 1)));
    adapt.post(new PrepareItemEnchantEvent(player, table, FakeItem.of("iron_pickaxe"), 0, offers));
    return offers.getFirst().cost();
  }

  @Test
  void soulLinkKeepsTheMarkedItemThroughDeath() {
    learn(EnchantingSoulLink.class, 5);
    player.setLevel(30);
    FakeItem marked = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5);
    EnchantingSoulVault.link(marked, "token-1");
    EnchantingSoulLink soulLink = (EnchantingSoulLink) adaptation(EnchantingSoulLink.class);
    soulLink.setStorage(player, "soul-link-token", "token-1");
    List<ItemRef> drops = new ArrayList<>(List.of(marked, FakeItem.of("dirt")));

    PlayerDeathEvent death = adapt.post(new PlayerDeathEvent(player, null, null, null, DamageCause.VOID, drops, 100, false,
        false, 0, 0, 0));

    assertEquals(1, death.drops().size());
    assertEquals(1D, profile.getData().getStat("enchanting.soul-link.items-saved"));

    adapt.post(new PlayerRespawnEvent(player, player.location(), false, false));
    platform.scheduler().advance(3);

    assertEquals(Id.minecraft("diamond_sword"), player.inventory().item(0).type());
    assertNull(soulLink.getStorageString(player, "soul-link-pending", null));
  }

  @Test
  void soulLinkStoresNothingWhenAnotherPluginKeepsTheInventoryLater() {
    learn(EnchantingSoulLink.class, 5);
    player.setLevel(30);
    FakeItem marked = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5);
    EnchantingSoulVault.link(marked, "token-1");
    EnchantingSoulLink soulLink = (EnchantingSoulLink) adaptation(EnchantingSoulLink.class);
    soulLink.setStorage(player, "soul-link-token", "token-1");
    player.inventory().setItem(0, marked);
    adapt.bus().register(this, PlayerDeathEvent.class, EventPriority.HIGHEST,
        (PlayerDeathEvent keep) -> keep.setKeepInventory(true));
    List<ItemRef> drops = new ArrayList<>(List.of(marked.copy(), FakeItem.of("dirt")));

    adapt.post(new PlayerDeathEvent(player, null, null, null, DamageCause.VOID, drops, 100, false, false, 0, 0, 0));
    adapt.post(new PlayerRespawnEvent(player, player.location(), false, false));
    platform.scheduler().advance(3);

    assertNull(soulLink.getStorageString(player, "soul-link-pending", null));
    assertEquals(1L, player.inventory().contents().stream()
        .filter((ItemRef item) -> item.type().equals(Id.minecraft("diamond_sword"))).count());
    assertEquals(30, player.level());
  }

  @Test
  void soulLinkWaitsForTheRespawnWhenThePlayerRejoinsDead() {
    learn(EnchantingSoulLink.class, 5);
    player.setLevel(30);
    FakeItem marked = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5);
    EnchantingSoulVault.link(marked, "token-1");
    EnchantingSoulLink soulLink = (EnchantingSoulLink) adaptation(EnchantingSoulLink.class);
    soulLink.setStorage(player, "soul-link-token", "token-1");
    adapt.post(new PlayerDeathEvent(player, null, null, null, DamageCause.VOID, new ArrayList<>(List.of(marked)), 100,
        false, false, 0, 0, 0));

    adapt.post(new PlayerJoinEvent(player));
    platform.scheduler().advance(20);
    player.setDead(true);
    platform.scheduler().advance(5);

    assertTrue(player.inventory().item(0).isEmpty());
    assertTrue(soulLink.getStorageString(player, "soul-link-pending", null) != null);

    player.setDead(false);
    adapt.post(new PlayerRespawnEvent(player, player.location(), false, false));
    platform.scheduler().advance(3);

    assertEquals(Id.minecraft("diamond_sword"), player.inventory().item(0).type());
    assertNull(soulLink.getStorageString(player, "soul-link-pending", null));
  }

  private static final Id MENDING = Id.minecraft("mending");

  private PlayerDeathEvent killWithSiphon(FakePlayer victim, PlayerRef killer, boolean keepInventory) {
    EnchantingArcaneSiphon siphon = (EnchantingArcaneSiphon) adaptation(EnchantingArcaneSiphon.class);
    siphon.getConfig().dropChanceBase = 1D;
    siphon.getConfig().maxDropChance = 1D;
    learn(EnchantingArcaneSiphon.class, 5);
    FakeItem chestplate = FakeItem.of("diamond_chestplate").enchant("mending", 1);
    victim.setEquipment(EquipmentSlot.CHEST, chestplate);
    List<ItemRef> drops = keepInventory ? new ArrayList<>() : new ArrayList<>(List.of(chestplate.copy()));
    return adapt.post(new PlayerDeathEvent(victim, killer, killer, killer, DamageCause.ENTITY_ATTACK, drops, 0,
        keepInventory, false, 0, 0, 0));
  }

  private static long books(PlayerDeathEvent death) {
    return death.drops().stream().filter((ItemRef item) -> item.type().equals(Id.minecraft("enchanted_book"))).count();
  }

  @Test
  void arcaneSiphonTakesTheEnchantOffTheGearAPlayerDropped() {
    FakePlayer victim = platform.player("Victim", 2.5D, 61D, 0.5D);

    PlayerDeathEvent death = killWithSiphon(victim, player, false);

    assertEquals(1L, books(death));
    ItemRef dropped = death.drops().stream().filter((ItemRef item) -> item.type().equals(Id.minecraft("diamond_chestplate")))
        .findFirst().orElseThrow();
    assertFalse(dropped.enchantments().containsKey(MENDING));
  }

  @Test
  void arcaneSiphonTakesNothingFromGearAPlayerKeeps() {
    FakePlayer victim = platform.player("Victim", 2.5D, 61D, 0.5D);

    PlayerDeathEvent death = killWithSiphon(victim, player, true);

    assertEquals(0L, books(death));
  }

  @Test
  void arcaneSiphonTakesNothingFromYourOwnDeath() {
    PlayerDeathEvent death = killWithSiphon(player, player, false);

    assertEquals(0L, books(death));
  }

  private Adaptation<?> adaptation(Class<? extends Adaptation<?>> type) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("enchanting");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return adaptation;
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  private void learn(Class<? extends Adaptation<?>> type, int level) {
    profile.getData().getSkillLine("enchanting").setAdaptation(adaptation(type), level);
  }
}
