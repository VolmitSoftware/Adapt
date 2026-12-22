package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.FoundGear;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Crafting, second ability: Pattern Book turns found gear into enchanted crafts. */
class PatternBookTest {
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final Id MENDING = Id.minecraft("mending");
  private static final Id CHESTPLATE = Id.minecraft("diamond_chestplate");
  private static final List<ItemRef> MATRIX = List.of(new FakeItem(Id.minecraft("diamond"), 1),
      new FakeItem(Id.minecraft("diamond"), 1));

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFoundChestplateBecomesAPatternAndIsConsumed() {
    PatternBook book = learn(1);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "pattern_book");
    bench.player.holding(found("diamond_chestplate", 3, 2));

    take();

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
    assertThat(book.read(bench.player)).singleElement().satisfies((PatternBook.Pattern pattern) -> {
      assertThat(pattern.kind()).isEqualTo("chestplate");
      assertThat(pattern.enchantments()).containsEntry(PROTECTION, 3).containsEntry(UNBREAKING, 2);
      assertThat(pattern.uses()).isEqualTo(4);
    });
    assertThat(cues).hasSize(1);
  }

  @Test
  void aCraftedChestplateComesOutWithThePatternAndUsesOneCraft() {
    PatternBook book = learn(1);
    bench.player.holding(found("diamond_chestplate", 3, 2));
    take();

    ItemRef result = prepare(FakeItem.tool("diamond_chestplate", 528));
    craft(result, ClickKind.LEFT);

    assertThat(result.enchantmentLevel(PROTECTION)).isEqualTo(3);
    assertThat(result.enchantmentLevel(UNBREAKING)).isEqualTo(2);
    assertThat(book.read(bench.player).getFirst().uses()).isEqualTo(3);
  }

  @Test
  void anotherKindOfGearIsNotEnchanted() {
    learn(1);
    bench.player.holding(found("diamond_chestplate", 3, 2));
    take();

    assertThat(prepare(FakeItem.tool("diamond_boots", 429)).enchantments()).isEmpty();
  }

  @Test
  void craftedGearNeverMakesAPattern() {
    PatternBook book = learn(3);
    ItemRef crafted = FakeItem.tool("diamond_chestplate", 528);
    crafted.setEnchantment(PROTECTION, 3);
    bench.player.holding(crafted);

    take();

    assertThat(book.read(bench.player)).isEmpty();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(CHESTPLATE);
  }

  @Test
  void gearAMobSpawnedWithFromASpawnerIsNeverFound() {
    PatternBook book = learn(3);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 3D, 3D);
    ItemRef worn = FakeItem.tool("iron_helmet", 165);
    worn.setEnchantment(PROTECTION, 2);
    zombie.setEquipment(EquipmentSlot.HEAD, worn);
    FoundGear.markSpawned(zombie, CreatureSpawnEvent.Reason.SPAWNER);
    bench.player.holding(zombie.equipment(EquipmentSlot.HEAD).copy());

    take();

    assertThat(book.read(bench.player)).isEmpty();
  }

  @Test
  void mendingIsStrippedFromThePattern() {
    PatternBook book = learn(1);
    ItemRef chestplate = found("diamond_chestplate", 3, 0);
    chestplate.setEnchantment(MENDING, 1);
    bench.player.holding(chestplate);

    take();

    assertThat(book.read(bench.player).getFirst().enchantments()).containsOnlyKeys(PROTECTION);
  }

  @Test
  void usesRunOutAtTheLevelsCount() {
    PatternBook book = learn(1);
    assertThat(book.uses(1)).isEqualTo(4);
    assertThat(book.uses(2)).isEqualTo(6);
    assertThat(book.uses(3)).isEqualTo(8);
    bench.player.holding(found("diamond_chestplate", 3, 2));
    take();

    for (int craft = 0; craft < 4; craft++) {
      craft(prepare(FakeItem.tool("diamond_chestplate", 528)), ClickKind.LEFT);
    }

    assertThat(book.read(bench.player)).isEmpty();
    assertThat(prepare(FakeItem.tool("diamond_chestplate", 528)).enchantments()).isEmpty();
  }

  @Test
  void theTopLevelRaisesOneEnchantmentAndNeverPastItsMax() {
    learn(3);
    bench.player.holding(found("diamond_chestplate", 3, 3));
    take();

    ItemRef raised = prepare(FakeItem.tool("diamond_chestplate", 528));

    assertThat(raised.enchantmentLevel(PROTECTION)).isEqualTo(4);
    assertThat(raised.enchantmentLevel(UNBREAKING)).isEqualTo(3);

    bench.player.holding(found("diamond_chestplate", 5, 3));
    take();
    ItemRef capped = prepare(FakeItem.tool("diamond_chestplate", 528));

    assertThat(capped.enchantmentLevel(PROTECTION)).isEqualTo(5);
    assertThat(capped.enchantmentLevel(UNBREAKING)).isEqualTo(4);
  }

  @Test
  void aLowerLevelCraftsThePatternUnraised() {
    learn(2);
    bench.player.holding(found("diamond_chestplate", 3, 3));
    take();

    assertThat(prepare(FakeItem.tool("diamond_chestplate", 528)).enchantmentLevel(PROTECTION)).isEqualTo(3);
  }

  @Test
  void aFullPatternListRefusesANewPattern() {
    PatternBook book = learn(1);
    bench.player.holding(found("diamond_chestplate", 3, 0));
    take();
    bench.player.holding(found("iron_sword", 3, 0));
    take();
    bench.player.holding(found("iron_boots", 3, 0));

    take();

    assertThat(book.read(bench.player)).hasSize(2);
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_boots"));
  }

  @Test
  void aShiftCraftLargerThanTheUsesLeftIsRefused() {
    PatternBook book = learn(1);
    bench.player.holding(found("diamond_chestplate", 3, 0));
    take();
    ItemRef result = prepare(FakeItem.tool("diamond_chestplate", 528));
    List<ItemRef> stacked = List.of(new FakeItem(Id.minecraft("diamond"), 8), new FakeItem(Id.minecraft("diamond"), 8));

    CraftItemEvent click = bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.SHIFT_LEFT,
        InventoryAction.MOVE_TO_OTHER_INVENTORY, -1, result, FakeItem.empty(), CHESTPLATE, CraftItemEvent.RecipeKind.SHAPED, stacked));

    assertThat(click.isCancelled()).isTrue();
    assertThat(book.read(bench.player).getFirst().uses()).isEqualTo(4);
  }

  private PatternBook learn(int level) {
    bench.ability("discovery", "crafting", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "crafting", AbilitySlot.SECOND, PatternBook.class);
  }

  private static ItemRef found(String type, int protection, int unbreaking) {
    ItemRef item = FakeItem.tool(type, 300);
    item.setEnchantment(PROTECTION, protection);
    if (unbreaking > 0) {
      item.setEnchantment(UNBREAKING, unbreaking);
    }
    FoundGear.mark(item);
    return item;
  }

  private void take() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setSneaking(false);
  }

  private ItemRef prepare(ItemRef result) {
    return bench.adapt.post(new PrepareItemCraftEvent(bench.player, MATRIX, result.type(), CraftItemEvent.RecipeKind.SHAPED,
        false, result)).result();
  }

  private void craft(ItemRef result, ClickKind kind) {
    CraftItemEvent click = bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, kind,
        InventoryAction.PICKUP_ALL, -1, result, FakeItem.empty(), result.type(), CraftItemEvent.RecipeKind.SHAPED, MATRIX));
    bench.adapt.post(new ItemCraftedEvent(bench.player, result.copy(), click.recipeKey()));
    bench.advance(2);
  }
}
