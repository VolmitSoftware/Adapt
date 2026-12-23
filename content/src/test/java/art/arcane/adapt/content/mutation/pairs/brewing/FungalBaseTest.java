package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Nether, second ability: Fungal Base brews awkward bases that carry an extra effect onward. */
class FungalBaseTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private BlockRef block;
  private FakeBrewingStand stand;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillNether.class));
    BrewTestKit.registries(bench.platform);
    block = bench.world.set(0, SignatureBench.Y, 0, "brewing_stand").blockAt(0, SignatureBench.Y, 0);
    stand = bench.world.brewingStand(new BlockPos(0, SignatureBench.Y, 0));
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void crimsonFungusBrewsAnAwkwardBaseCarryingFireResistanceForTheLevelLength() {
    bench.ability("brewing", "nether", AbilitySlot.SECOND, 1);
    FungalBase ability = bench.handler("brewing", "nether", AbilitySlot.SECOND, FungalBase.class);
    BrewingRecipe crimson = recipe(ability, "crimson_fungus");

    ItemRef base = finish(crimson);

    assertThat(base.potionContents().orElseThrow().potion()).isEqualTo(Id.minecraft("awkward"));
    assertThat(base.potionContents().orElseThrow().customEffects())
        .containsExactly(EffectInstance.of(BrewTestKit.FIRE_RESISTANCE, 600, 0).withParticles(true));
    assertThat(Brews.brewedBy(base, bench.player)).isTrue();
  }

  @Test
  void theTopLevelWarpedBaseCarriesSlowFallingForNinetySecondsIntoTheNextBrew() {
    bench.ability("brewing", "nether", AbilitySlot.SECOND, 3);
    FungalBase ability = bench.handler("brewing", "nether", AbilitySlot.SECOND, FungalBase.class);
    ItemRef base = finish(recipe(ability, "warped_fungus"));

    List<ItemRef> results = new ArrayList<>(List.of(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"))));
    BrewEvent brew = bench.adapt.post(new BrewEvent(block, FakeItem.of("sugar"), List.of(base), results, 10, 0));

    assertThat(Brews.effects(brew.results().get(0)))
        .contains(EffectInstance.of(BrewTestKit.SLOW_FALLING, 1800, 0).withParticles(true), EffectInstance.of(BrewTestKit.SPEED, 3600, 0));
  }

  @Test
  void aPlainAwkwardPotionBrewsAsUsual() {
    bench.ability("brewing", "nether", AbilitySlot.SECOND, 3);
    List<ItemRef> results = new ArrayList<>(List.of(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"))));

    BrewEvent brew = bench.adapt.post(new BrewEvent(block, FakeItem.of("sugar"),
        List.of(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward"))), results, 10, 0));

    assertThat(brew.results().get(0).potionContents().orElseThrow().customEffects()).isEmpty();
  }

  @Test
  void aBrewerWithoutTheAbilityKeepsThePlainRecipeResult() {
    bench.kit.mutate("brewing", "nether");
    FungalBase ability = bench.handler("brewing", "nether", AbilitySlot.SECOND, FungalBase.class);

    ItemRef base = finish(recipe(ability, "crimson_fungus"));

    assertThat(base.data().has(FungalBase.EXTRA)).isFalse();
  }

  @Test
  void aChangedBrewingTimeAppliesToTheNextBrew() {
    bench.ability("brewing", "nether", AbilitySlot.SECOND, 1);
    FungalBase ability = bench.handler("brewing", "nether", AbilitySlot.SECOND, FungalBase.class);
    ability.getConfig().brewingTicks = 7;

    assertThat(ability.getBrewingRecipes()).extracting(BrewingRecipe::brewingTicks).containsExactly(7, 7);
    startBrew(recipe(ability, "crimson_fungus"));
    bench.advance(12);

    ItemRef base = stand.bottle(0);
    assertThat(base.data().has(FungalBase.EXTRA)).isTrue();
    assertThat(base.potionContents().orElseThrow().customEffects())
        .containsExactly(EffectInstance.of(BrewTestKit.FIRE_RESISTANCE, 600, 0).withParticles(true));
  }

  @Test
  void aBrewingTimeChangedMidBrewLeavesTheRunningBrewAlone() {
    bench.ability("brewing", "nether", AbilitySlot.SECOND, 1);
    FungalBase ability = bench.handler("brewing", "nether", AbilitySlot.SECOND, FungalBase.class);
    ability.getConfig().brewingTicks = 20;
    startBrew(recipe(ability, "crimson_fungus"));
    bench.advance(10);
    int fuel = stand.fuelLevel();

    ability.getConfig().brewingTicks = 400;
    click();
    bench.advance(15);

    assertThat(stand.bottle(0).data().has(FungalBase.EXTRA)).isTrue();
    assertThat(stand.fuelLevel()).isEqualTo(fuel);
  }

  /** Loads the stand for {@code recipe} and clicks it, as a player who filled it by hand. */
  private void startBrew(BrewingRecipe recipe) {
    stand.setBottle(0, recipe.basePotion().copy());
    stand.setIngredient(FakeItem.of(recipe.ingredient().path()));
    FakeItem powder = FakeItem.of("blaze_powder");
    powder.setAmount(4);
    stand.setFuel(powder);
    stand.view(bench.player);
    bench.player.openContainer(block);
    click();
  }

  private void click() {
    bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.BREWING, InventoryKind.BREWING, 0, 0,
        SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PLACE_ALL, -1, FakeItem.empty(), FakeItem.empty()));
  }

  private ItemRef finish(BrewingRecipe recipe) {
    stand.setBottle(0, recipe.result().copy());
    bench.adapt.post(new AdaptBrewCompleteEvent(block, recipe.id().toString(), bench.player.uuid(), 1));
    return stand.bottle(0);
  }

  private static BrewingRecipe recipe(FungalBase ability, String fungus) {
    return ability.getBrewingRecipes().stream().filter((BrewingRecipe r) -> r.ingredient().equals(Id.minecraft(fungus)))
        .findFirst().orElseThrow();
  }
}
