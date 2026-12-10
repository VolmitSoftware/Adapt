package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Deconstruction runs the item's own crafting recipe backwards. Adapt's ability recipes, such as Ossuary Repair's bone
 * mending that shows an iron chestplate, would hand back bones and are never reversed.
 */
class CraftingDeconstructionRecipeTest {
  private static final Id CHESTPLATE = Id.minecraft("iron_chestplate");
  private static final Id INGOT = Id.minecraft("iron_ingot");
  private static final Id BONE = Id.minecraft("bone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDropWithNothingToSalvageSaysSo() {
    bench.profile.getData().getSkillLine("crafting").setAdaptation(bench.registry.getAdaptation(CraftingDeconstruction.ID), 1);
    bench.world.dropItem(new Vec3(0.5D, 61D, 3.5D), FakeItem.of("dirt"));
    ItemRef shears = FakeItem.tool("shears", 238);
    bench.player.holding(shears);
    bench.player.setSneaking(true);

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, shears, null,
        null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Nothing to salvage"));
  }

  @Test
  void aChestplateRecipeGivesBackHalfItsIngots() {
    RecipeView chestplate = new EngineRecipeView(CHESTPLATE, RecipeView.Kind.SHAPED, List.of("I I", "III", "III"),
        Map.of('I', RecipeChoice.ofTypes(List.of(INGOT))), List.of(), FakeItem.of("iron_chestplate"));

    assertThat(CraftingDeconstruction.reversible(chestplate)).isTrue();
    assertThat(offered(chestplate)).containsExactly("minecraft:iron_ingot x4");
  }

  @Test
  void anAbilityRecipeShowingTheChestplateIsNotReversed() {
    List<RecipeChoice> mending = new ArrayList<>();
    mending.add(RecipeChoice.ofTypes(List.of(Id.minecraft("iron_boots"))));
    for (int bone = 0; bone < 8; bone++) {
      mending.add(RecipeChoice.ofTypes(List.of(BONE)));
    }
    RecipeView ossuary = new EngineRecipeView(Id.adapt("crafting-ossuary-8"), RecipeView.Kind.SHAPELESS, List.of(),
        Map.of(), mending, FakeItem.of("iron_chestplate"));

    assertThat(offered(ossuary)).containsExactly("minecraft:bone x4");
    assertThat(CraftingDeconstruction.reversible(ossuary)).isFalse();
  }

  private static List<String> offered(RecipeView recipe) {
    List<String> offered = new ArrayList<>();
    for (ItemRef item : CraftingDeconstruction.getDeconstructionOfferings(FakeItem.of("iron_chestplate"), recipe)) {
      offered.add(item.type() + " x" + item.amount());
    }
    return offered;
  }
}
