package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.LockedContainers;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Crafting, first ability: Assembly Golem crafts a framed item from the home chest. */
class AssemblyGolemTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillCrafting.class;
  }

  @Override
  String partner() {
    return "crafting";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void framedBreadCraftsFromWheat() {
    learn(1);
    assertThat(handler(AssemblyGolem.class)).isNotNull();
    recipes();
    FakeContainer chest = sorterAt(stack("wheat", 6));
    frame(8, 10, "bread");

    pulse();

    assertThat(count(chest, "bread")).isEqualTo(1);
    assertThat(count(chest, "wheat")).isEqualTo(3);
  }

  @Test
  void levelTwoCraftsSticksFromLogsForATorch() {
    learn(2);
    recipes();
    FakeContainer chest = sorterAt(stack("coal", 1), stack("oak_log", 1));
    frame(8, 10, "torch");

    pulse();

    assertThat(count(chest, "torch")).isEqualTo(4);
    assertThat(count(chest, "oak_log")).isZero();
    assertThat(count(chest, "oak_planks")).isEqualTo(2);
    assertThat(count(chest, "stick")).isEqualTo(3);
  }

  @Test
  void levelOneCraftsNoParts() {
    learn(1);
    recipes();
    FakeContainer chest = sorterAt(stack("coal", 1), stack("oak_log", 1));
    frame(8, 10, "torch");

    pulse();

    assertThat(count(chest, "torch")).isZero();
    assertThat(count(chest, "oak_log")).isEqualTo(1);
  }

  @Test
  void cakeCraftReturnsThreeEmptyBucketsToTheChest() {
    learn(1);
    recipes();
    FakeContainer chest = sorterAt(stack("milk_bucket", 1), stack("milk_bucket", 1), stack("milk_bucket", 1), stack("sugar", 2),
        stack("egg", 1), stack("wheat", 3));
    frame(8, 10, "cake");

    pulse();

    assertThat(count(chest, "cake")).isEqualTo(1);
    assertThat(count(chest, "bucket")).isEqualTo(3);
    assertThat(count(chest, "milk_bucket")).isZero();
  }

  @Test
  void aGolemCraftNeverCarriesAMasterworkRoll() {
    learn(1);
    bench.upgrade("crafting", GrandArtisan.class, 1);
    recipes();
    FakeContainer chest = sorterAt(stack("iron_ingot", 3), stack("stick", 2));
    frame(8, 10, "iron_pickaxe");

    pulse();

    ItemRef pickaxe = first(chest, "iron_pickaxe");
    assertThat(pickaxe).isNotNull();
    assertThat(pickaxe.data().get(CraftingMasterwork.MASTERWORK_KEY)).isNull();
    assertThat(CraftingMasterwork.bonus(pickaxe)).isNull();
  }

  @Test
  void thriftyHandsFromGrandArtisanNeverRefundsAGolemCraft() {
    learn(1);
    bench.upgrade("crafting", GrandArtisan.class, 1);
    recipes();
    FakeContainer chest = sorterAt(stack("wheat", 3));
    frame(8, 10, "bread");

    pulse();

    assertThat(count(chest, "bread")).isEqualTo(1);
    assertThat(count(chest, "wheat")).isZero();
  }

  @Test
  void aMissingIngredientPausesWithoutUsingAnything() {
    learn(3);
    recipes();
    FakeContainer chest = sorterAt(stack("oak_log", 1));
    frame(8, 10, "torch");

    pulse();

    assertThat(count(chest, "oak_log")).isEqualTo(1);
    assertThat(count(chest, "oak_planks")).isZero();
    assertThat(count(chest, "torch")).isZero();
  }

  @Test
  void levelThreeRunsThreeTablesAndLevelOneOne() {
    learn(3);
    recipes();
    FakeContainer chest = sorterAt(stack("wheat", 12));
    frame(8, 10, "bread");
    frame(10, 8, "bread");
    frame(6, 8, "bread");

    pulse();

    assertThat(count(chest, "bread")).isEqualTo(3);
  }

  @Test
  void levelOneRunsOneTable() {
    learn(1);
    recipes();
    FakeContainer chest = sorterAt(stack("wheat", 12));
    frame(8, 10, "bread");
    frame(10, 8, "bread");
    frame(6, 8, "bread");

    pulse();

    assertThat(count(chest, "bread")).isEqualTo(1);
  }

  @Test
  void aChestTheOwnerMayNotOpenIsLeftAlone() {
    learn(1);
    recipes();
    FakeContainer chest = sorterAt(stack("wheat", 6));
    frame(8, 10, "bread");
    try (LockedContainers claim = LockedContainers.register()) {
      pulse();
    }

    assertThat(count(chest, "wheat")).isEqualTo(6);
  }

  @Test
  void aGolemOutOfWorkModeDoesNotCraft() {
    learn(1);
    recipes();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D).mode(GolemMode.FOLLOW);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    chest.setItem(0, stack("wheat", 6));
    frame(8, 10, "bread");

    pulse();

    assertThat(count(chest, "bread")).isZero();
  }

  private FakeContainer sorterAt(FakeItem... items) {
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D).mode(GolemMode.WORK);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    for (int slot = 0; slot < items.length; slot++) {
      chest.setItem(slot, items[slot]);
    }
    return chest;
  }

  /** A crafting table at ({@code x}, Y, {@code z}) with a frame on its top that the player fills with {@code item}. */
  private void frame(int x, int z, String item) {
    bench.world.set(x, SignatureBench.Y, z, "crafting_table");
    FakeEntity frame = bench.world.add(new FakeEntity(Id.minecraft("item_frame"), new Loc(bench.world, x + 0.5D, SignatureBench.Y + 1D, z + 0.5D)));
    bench.player.holding(FakeItem.of(item));
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, frame, Hand.MAIN_HAND, new Vec3(x + 0.5D, SignatureBench.Y + 1D, z + 0.5D)));
  }

  private void pulse() {
    handler(AssemblyGolem.class).pulse(bench.player);
    bench.advance(2);
  }

  private void recipes() {
    shapeless("bread", 1, "wheat", "wheat", "wheat");
    shapeless("oak_planks", 4, "oak_log");
    shaped("stick", 4, List.of("P", "P"), Map.of('P', "oak_planks"));
    shaped("torch", 4, List.of("C", "S"), Map.of('C', "coal", 'S', "stick"));
    shaped("iron_pickaxe", 1, List.of("III", " S ", " S "), Map.of('I', "iron_ingot", 'S', "stick"));
    shapeless("cake", 1, "milk_bucket", "milk_bucket", "milk_bucket", "sugar", "sugar", "egg", "wheat", "wheat", "wheat");
  }

  private void shapeless(String result, int amount, String... inputs) {
    List<RecipeChoice> choices = new ArrayList<>();
    for (String input : inputs) {
      choices.add(RecipeChoice.ofTypes(List.of(Id.minecraft(input))));
    }
    bench.platform.recipes().serverRecipe(new EngineRecipeView(Id.minecraft(result), RecipeView.Kind.SHAPELESS, List.of(), Map.of(),
        choices, stack(result, amount)));
  }

  private void shaped(String result, int amount, List<String> shape, Map<Character, String> keys) {
    Map<Character, RecipeChoice> choices = new LinkedHashMap<>();
    keys.forEach((Character key, String type) -> choices.put(key, RecipeChoice.ofTypes(List.of(Id.minecraft(type)))));
    bench.platform.recipes().serverRecipe(new EngineRecipeView(Id.minecraft(result), RecipeView.Kind.SHAPED, shape, choices, List.of(),
        stack(result, amount)));
  }

  private static FakeItem stack(String type, int amount) {
    FakeItem item = FakeItem.of(type);
    item.setAmount(amount);
    return item;
  }

  private static ItemRef first(FakeContainer chest, String type) {
    for (ItemRef item : chest.contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(Id.minecraft(type))) {
        return item;
      }
    }
    return null;
  }

  private static int count(FakeContainer chest, String type) {
    int total = 0;
    for (ItemRef item : chest.contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(Id.minecraft(type))) {
        total += item.amount();
      }
    }
    return total;
  }
}
