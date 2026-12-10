package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class EnchantingMasteriesTest {
  private static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> enchanting;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Grinder", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillEnchanting.class));
    profile = adapt.join(player);
    enchanting = adapt.core().getAdaptServer().getSkillRegistry().getSkill("enchanting");
    PlayerSkillLine line = profile.getData().getSkillLine("enchanting");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), enchanting)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void enchantingDeclaresTwoMasteriesOverSevenAdaptationsAndACapstone() {
    assertThat(enchanting.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(GrindersArt.ID, Soulwright.ID);
    assertThat(enchanting.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(enchanting, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> enchanting.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(enchanting.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(7);
    assertThat(Masteries.capstoneText(enchanting)).contains("20", "30");
  }

  @Test
  void grindersArtSavesTheHighestLevelEnchantment() {
    buy(GrindersArt.ID);
    certainRecovery();

    for (int i = 0; i < 12; i++) {
      grind(FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 1).enchant("unbreaking", 3).enchant("knockback", 2));
    }

    assertThat(books().stream().mapToInt(ItemRef::amount).sum()).isEqualTo(12);
    assertThat(books()).allSatisfy((ItemRef book) -> assertThat(book.storedEnchantments()).isEqualTo(Map.of(UNBREAKING, 3)));
  }

  @Test
  void withoutGrindersArtARecoverySavesARandomEnchantment() {
    certainRecovery();

    Set<Id> saved = new HashSet<>();
    for (int i = 0; i < 30; i++) {
      grind(FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 1).enchant("unbreaking", 3).enchant("knockback", 2));
      books().forEach((ItemRef book) -> saved.addAll(book.storedEnchantments().keySet()));
      for (int slot = 0; slot < 36; slot++) {
        player.inventory().clear(slot);
      }
    }

    assertThat(saved).hasSizeGreaterThan(1);
  }

  @Test
  void soulwrightChargesABookAnywhereInTheInventoryFromASiphonKill() {
    buy(Soulwright.ID);
    siphonAndEcho();
    player.inventory().setItem(20, book());

    kill();

    assertThat(player.inventory().item(20).storedEnchantments()).isEqualTo(Map.of(SHARPNESS, 2));
  }

  @Test
  void withoutSoulwrightASiphonKillLeavesACarriedBookAlone() {
    siphonAndEcho();
    player.inventory().setItem(20, book());

    kill();

    assertThat(player.inventory().item(20).storedEnchantments()).isEqualTo(Map.of(SHARPNESS, 1));
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndCapsTheAnvilAtTwenty() {
    assertThat(Masteries.buyCapstone(profile.getData(), enchanting)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    buy(GrindersArt.ID);
    buy(Soulwright.ID);
    assertThat(prepare(52).repairCost()).isEqualTo(30);

    assertThat(Masteries.buyCapstone(profile.getData(), enchanting)).isEqualTo(Masteries.Purchase.BOUGHT);

    assertThat(prepare(52).repairCost()).isEqualTo(20);
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), enchanting, Masteries.group(enchanting, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = enchanting.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("enchanting").setAdaptation(adaptation, level);
    return adaptation;
  }

  private void certainRecovery() {
    EnchantingGrindstoneRecovery recovery = learn(EnchantingGrindstoneRecovery.class, 3);
    recovery.getConfig().recoverChanceBase = 1D;
    recovery.getConfig().maxRecoverChance = 1D;
    recovery.getConfig().cooldownTicksBase = 0D;
    recovery.getConfig().minimumCooldownTicks = 0;
  }

  private void siphonAndEcho() {
    learn(EnchantingArcaneSiphon.class, 1);
    learn(EnchantingEchoOfKnowledge.class, 1).getConfig().chargeThreshold = 10;
  }

  private void grind(ItemRef enchanted) {
    FakeInventory grindstone = new FakeInventory();
    grindstone.setItem(0, enchanted);
    player.openMenu(grindstone, null);
    player.inventory().setCursor(null);
    ItemRef result = FakeItem.tool(enchanted.type().path(), 250);
    adapt.post(new InventoryClickEvent(player, InventoryKind.GRINDSTONE, InventoryKind.GRINDSTONE, 2, 2,
        SlotKind.RESULT, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, result, FakeItem.empty()));
    grindstone.setItem(0, null);
    player.inventory().setCursor(result.copy());
    platform.scheduler().advance(1);
  }

  private List<ItemRef> books() {
    return player.inventory().contents().stream()
        .filter((ItemRef item) -> item != null && item.type().equals(ENCHANTED_BOOK))
        .toList();
  }

  private static ItemRef book() {
    FakeItem book = new FakeItem(ENCHANTED_BOOK, 1);
    book.setStoredEnchantment(SHARPNESS, 1);
    return book;
  }

  private void kill() {
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 61D, 0.5D)));
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250).enchant("sharpness", 2));
    adapt.post(new EntityDeathEvent(zombie, player, player, player, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
  }

  private PrepareAnvilEvent prepare(int cost) {
    ItemRef sword = FakeItem.tool("diamond_sword", 1561);
    return adapt.post(new PrepareAnvilEvent(player, InventoryKind.ANVIL, List.of(sword, new FakeItem(ENCHANTED_BOOK, 1)),
        sword.copy(), "", cost));
  }
}
