package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Crafting, second ability: Herbal Temper steers a Grand Artisan reforge with an off-hand crop. */
class HerbalTemperTest {
  private static final Id KEY = Id.adapt("herbal_temper");
  private static final Id SWORD = Id.minecraft("diamond_sword");
  private static final Id BOOTS = Id.minecraft("diamond_boots");
  private static final Id DIAMOND = Id.minecraft("diamond");
  private static final Id WART = Id.minecraft("nether_wart");
  private static final Id BERRIES = Id.minecraft("sweet_berries");
  private static final Id DAMAGE = Id.minecraft("attack_damage");
  private static final Id SPEED = Id.minecraft("movement_speed");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeInventory table;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillCrafting.class));
    table = new FakeInventory();
    bench.player.openMenu(table, bench.player.location());
    bench.player.setLevel(30);
    bench.platform.items().durability("diamond_sword", 1561);
    bench.platform.items().durability("diamond_boots", 429);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void levelTwoGuaranteesTheCropsFamilyAndSpendsEightCrops() {
    learn(2);
    bench.player.inventory().setOffHand(new FakeItem(WART, 10));

    ItemRef sword = reforge(FakeItem.tool("diamond_sword", 1561), SWORD);

    AttributeMod temper = modifier(sword, DAMAGE);
    assertThat(temper).isNotNull();
    assertThat(temper.amount()).isBetween(0.5D, 1D);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(2);
  }

  @Test
  void levelThreeTempersAtTheTopOfTheRange() {
    learn(3);
    bench.player.inventory().setOffHand(new FakeItem(WART, 8));

    ItemRef sword = reforge(FakeItem.tool("diamond_sword", 1561), SWORD);

    assertThat(modifier(sword, DAMAGE).amount()).isEqualTo(1D);
    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void levelOneWeighsTheFamilyAtThreeTimesTheEdgeChance() {
    HerbalTemper temper = learn(1);
    int landed = 0;
    int tries = 400;
    for (int seed = 0; seed < tries; seed++) {
      FakeItem gear = FakeItem.tool("diamond_sword", 1000 + seed);
      landed += temper.roll(bench.player, gear, new FakeItem(WART, 8)) == null ? 0 : 1;
    }

    assertThat(landed / (double) tries).isBetween(0.3D, 0.6D);
  }

  @Test
  void armorTakesArmorFamiliesAndWeaponsRefuseThem() {
    HerbalTemper temper = learn(2);

    assertThat(temper.roll(bench.player, FakeItem.tool("diamond_sword", 1561), new FakeItem(BERRIES, 8))).isNull();
    assertThat(temper.roll(bench.player, FakeItem.tool("diamond_boots", 429), new FakeItem(WART, 8))).isNull();

    bench.player.inventory().setOffHand(new FakeItem(BERRIES, 8));
    ItemRef boots = reforge(FakeItem.tool("diamond_boots", 429), BOOTS);

    AttributeMod speed = modifier(boots, SPEED);
    assertThat(speed.operation()).isEqualTo(AttributeOperation.ADD_MULTIPLIED_BASE);
    assertThat(modifier(boots, DAMAGE)).isNull();
  }

  @Test
  void aRetemperReplacesTheOldBonusAndNeverPassesTheCap() {
    HerbalTemper temper = learn(3);
    ItemRef sword = FakeItem.tool("diamond_sword", 1561);
    HerbalTemper.Temper wart = temper.roll(bench.player, sword, new FakeItem(WART, 8));
    ItemRef once = temper.temper(sword, wart);
    HerbalTemper.Temper cocoa = temper.roll(bench.player, once, new FakeItem(Id.minecraft("cocoa_beans"), 8));

    ItemRef twice = temper.temper(once, cocoa);

    assertThat(modifier(twice, DAMAGE)).isNull();
    assertThat(modifier(twice, Id.minecraft("attack_speed")).amount()).isEqualTo(0.25D);
    assertThat(twice.lore()).hasSize(once.lore().size());
  }

  @Test
  void fewerThanEightCropsLeaveTheReforgeAlone() {
    learn(3);
    bench.player.inventory().setOffHand(new FakeItem(WART, 7));

    ItemRef sword = reforge(FakeItem.tool("diamond_sword", 1561), SWORD);

    assertThat(modifier(sword, DAMAGE)).isNull();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(7);
  }

  @Test
  void withoutTheAbilityTheCropsDoNothing() {
    bench.kit.mutate("herbalism", "crafting");
    bench.upgrade("crafting", GrandArtisan.class, 1);
    learnMasterwork();
    bench.player.inventory().setOffHand(new FakeItem(WART, 8));

    ItemRef sword = reforge(FakeItem.tool("diamond_sword", 1561), SWORD);

    assertThat(modifier(sword, DAMAGE)).isNull();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(8);
  }

  @Test
  void takingATemperedReforgePlaysItsCue() {
    learn(2);
    bench.player.inventory().setOffHand(new FakeItem(WART, 8));
    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      reforge(FakeItem.tool("diamond_sword", 1561), SWORD);

      assertThat(spy.named("herbal_temper")).singleElement()
          .satisfies((HerbalismCueSpy.Sent sent) -> assertThat(sent.args().id("crop", null)).isEqualTo(WART));
    }
  }

  private HerbalTemper learn(int level) {
    bench.ability("herbalism", "crafting", AbilitySlot.SECOND, level);
    bench.upgrade("crafting", GrandArtisan.class, 1);
    learnMasterwork();
    return bench.handler("herbalism", "crafting", AbilitySlot.SECOND, HerbalTemper.class);
  }

  private void learnMasterwork() {
    CraftingMasterwork masterwork = bench.registry.getSkill("crafting").getAdaptations().stream()
        .filter(CraftingMasterwork.class::isInstance).map(CraftingMasterwork.class::cast).findFirst().orElseThrow();
    bench.profile.getData().getSkillLine("crafting").setAdaptation(masterwork, 1);
  }

  /** Puts {@code gear} and a diamond on the table, reforges it and returns the piece handed over. */
  private ItemRef reforge(ItemRef gear, Id type) {
    table.setItem(0, FakeItem.empty());
    table.setItem(1, gear);
    table.setItem(2, new FakeItem(DIAMOND, 1));
    bench.adapt.post(new PrepareResultEvent(bench.player, InventoryKind.SMITHING,
        List.of(table.item(0), table.item(1), table.item(2)), null));
    bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.SMITHING, InventoryKind.SMITHING, 3, 3,
        SlotKind.RESULT, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, table.item(3), FakeItem.empty()));
    int slot = bench.player.inventory().first(type);
    assertThat(slot).as("reforged piece handed over").isNotNegative();
    return bench.player.inventory().item(slot);
  }

  private static @Nullable AttributeMod modifier(ItemRef item, Id attribute) {
    return ((FakeItem) item).attributeModifier(attribute, KEY);
  }
}
