package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Herbalism, first ability: Wild Ingredients brews flower effects into awkward potions. */
class WildIngredientsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillHerbalism.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aPoppyBrewsThirtySecondsOfNightVisionAtTheFirstLevel() {
    bench.ability("brewing", "herbalism", AbilitySlot.FIRST, 1);
    WildIngredients ability = bench.handler("brewing", "herbalism", AbilitySlot.FIRST, WildIngredients.class);

    ItemRef potion = finish(recipe(ability, "poppy"));

    assertThat(Brews.effects(potion)).containsExactly(EffectInstance.of(BrewTestKit.NIGHT_VISION, 600, 0));
  }

  @Test
  void theTopLevelUnlocksTheWitherRoseForAMinute() {
    bench.ability("brewing", "herbalism", AbilitySlot.FIRST, 3);
    WildIngredients ability = bench.handler("brewing", "herbalism", AbilitySlot.FIRST, WildIngredients.class);

    ItemRef potion = finish(recipe(ability, "wither_rose"));

    assertThat(Brews.effects(potion)).containsExactly(EffectInstance.of(BrewTestKit.WITHER, 1200, 0));
  }

  @Test
  void aFlowerNotYetUnlockedLeavesTheBottlesAwkward() {
    bench.ability("brewing", "herbalism", AbilitySlot.FIRST, 1);
    WildIngredients ability = bench.handler("brewing", "herbalism", AbilitySlot.FIRST, WildIngredients.class);

    ItemRef potion = finish(recipe(ability, "wither_rose"));

    assertThat(Brews.effects(potion)).isEmpty();
  }

  private static BrewingRecipe recipe(WildIngredients ability, String flower) {
    return ability.getBrewingRecipes().stream().filter((BrewingRecipe r) -> r.ingredient().equals(Id.minecraft(flower)))
        .findFirst().orElseThrow();
  }

  private ItemRef finish(BrewingRecipe recipe) {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    FakeBrewingStand inside = bench.world.brewingStand(stand.pos());
    inside.setBottle(0, recipe.result().copy());
    bench.adapt.post(new AdaptBrewCompleteEvent(stand, recipe.id().toString(), bench.player.uuid(), 1));
    return inside.bottle(0);
  }
}
