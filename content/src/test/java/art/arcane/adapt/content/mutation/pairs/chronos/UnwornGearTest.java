package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Enchanting, first ability: an Instant Recall turns back enchanted gear. */
class UnwornGearTest {
  private static final Id CHESTPLATE = Id.minecraft("diamond_chestplate");
  private static final Id HELMET = Id.minecraft("diamond_helmet");
  private static final Id PROTECTION = Id.minecraft("protection");

  @TempDir
  Path data;

  private SignatureBench bench;
  private RecallKitBench recall;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillEnchanting.class));
    recall = new RecallKitBench(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRecallGivesBackAThirdOfTheEnchantedWearAtTheFirstLevel() {
    bench.ability("chronos", "enchanting", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("chronos", "enchanting", AbilitySlot.FIRST, UnwornGear.class)).isNotNull();
    recall.mark();
    wear(EquipmentSlot.CHEST, enchanted(CHESTPLATE, 528), 100);
    recall.walkTo(10.5D, 0.5D);

    recall.recall();

    assertThat(bench.player.inventory().armor(EquipmentSlot.CHEST).damage()).isEqualTo(67);
  }

  @Test
  void theTopLevelReturnsAnEnchantedItemThatBroke() {
    bench.ability("chronos", "enchanting", AbilitySlot.FIRST, 3);
    recall.mark();
    FakeItem helmet = enchanted(HELMET, 363);
    bench.adapt.post(new PlayerItemDamageEvent(bench.player, helmet, 50, 50));
    helmet.setDamage(363);
    bench.adapt.post(new PlayerItemBreakEvent(bench.player, helmet));
    recall.walkTo(10.5D, 0.5D);

    recall.recall();

    ItemRef back = bench.player.inventory().contents().stream()
        .filter((ItemRef item) -> item != null && HELMET.equals(item.type())).findFirst().orElseThrow();
    assertThat(back.damage()).isEqualTo(313);
    assertThat(back.enchantmentLevel(PROTECTION)).isEqualTo(2);
  }

  @Test
  void plainGearIsLeftWorn() {
    bench.ability("chronos", "enchanting", AbilitySlot.FIRST, 3);
    recall.mark();
    wear(EquipmentSlot.CHEST, FakeItem.tool(CHESTPLATE, 528), 100);
    recall.walkTo(10.5D, 0.5D);

    recall.recall();

    assertThat(bench.player.inventory().armor(EquipmentSlot.CHEST).damage()).isEqualTo(100);
  }

  @Test
  void gearVoidReturnSalvagedIsNotAlsoReturnedWhole() {
    bench.close();
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillEnchanting.class, SkillRift.class, SkillCrafting.class));
    recall = new RecallKitBench(bench);
    Id iron = Id.minecraft("iron_ingot");
    bench.platform.recipes().serverRecipe(new EngineRecipeView(HELMET, RecipeView.Kind.SHAPED,
        List.of("III", "I I"), Map.of('I', RecipeChoice.ofTypes(List.of(iron))), List.of(),
        FakeItem.tool(HELMET, 363)));
    bench.ability("chronos", "enchanting", AbilitySlot.FIRST, 3);
    bench.ability("rift", "crafting", AbilitySlot.THIRD, 3);
    recall.mark();
    FakeItem helmet = enchanted(HELMET, 363);
    helmet.setDamage(363);
    bench.adapt.post(new PlayerItemBreakEvent(bench.player, helmet));
    assertThat(bench.player.enderChest().contains(iron, 1)).isTrue();
    recall.walkTo(10.5D, 0.5D);

    recall.recall();

    assertThat(bench.player.inventory().contents()).noneMatch((ItemRef item) -> item != null && HELMET.equals(item.type()));
  }

  private static FakeItem enchanted(Id type, int maxDamage) {
    FakeItem item = FakeItem.tool(type, maxDamage);
    item.setEnchantment(PROTECTION, 2);
    return item;
  }

  private void wear(EquipmentSlot slot, FakeItem item, int amount) {
    item.setDamage(amount);
    bench.player.inventory().setArmor(slot, item);
    bench.adapt.post(new PlayerItemDamageEvent(bench.player, bench.player.inventory().armor(slot), amount, amount));
  }
}
