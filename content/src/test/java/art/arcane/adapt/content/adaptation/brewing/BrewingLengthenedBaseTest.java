package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BrewingLengthenedBaseTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id SWIFTNESS = Id.minecraft("swiftness");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private BlockRef standBlock;
  private FakeBrewingStand stand;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.host().potion(SWIFTNESS, EffectInstance.of(SPEED, 3_600, 0));
    platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    player = platform.player("Brewer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillBrewing.class));
    profile = adapt.join(player);
    standBlock = platform.world().set(0, 60, 0, "brewing_stand").blockAt(0, 60, 0);
    stand = (FakeBrewingStand) standBlock.brewingStand().orElseThrow();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aSwiftnessPotionLingeringBrewLengthenedStillBrewsIntoHaste() {
    BrewingHaste haste = original(BrewingHaste.class);
    profile.getData().getSkillLine("brewing").setAdaptation(haste, 1);
    BrewingRecipe recipe = haste.getBrewingRecipes().getFirst();
    ItemRef lengthened = recipe.basePotion().copy();
    PotionContents contents = lengthened.potionContents().orElseThrow();
    assertThat(BrewingDuration.extend(lengthened, contents, 0D, 2D, true)).isTrue();
    assertThat(lengthened.isSimilar(recipe.basePotion())).isFalse();

    stand.setBottle(0, lengthened);
    stand.setIngredient(FakeItem.of("amethyst_shard"));
    FakeItem fuel = FakeItem.of("blaze_powder");
    fuel.setAmount(2);
    stand.setFuel(fuel);
    player.openContainer(standBlock);
    adapt.post(new InventoryClickEvent(player, InventoryKind.BREWING, InventoryKind.BREWING, 0, 0, SlotKind.CONTAINER,
        ClickKind.LEFT, InventoryAction.PLACE_ALL, -1, FakeItem.empty(), FakeItem.empty()));
    platform.scheduler().advance(recipe.brewingTicks() + 5);

    assertThat(stand.bottle(0).isSimilar(recipe.result())).isTrue();
  }

  @Test
  void aBottleOfAnotherPotionTypeIsNotTakenAsTheBase() {
    BrewingRecipe recipe = original(BrewingHaste.class).getBrewingRecipes().getFirst();
    FakeItem other = new FakeItem(Id.minecraft("potion"), 1);
    other.setPotionContents(PotionContents.of(Id.minecraft("night_vision")));
    FakeItem splash = new FakeItem(Id.minecraft("splash_potion"), 1);
    splash.setPotionContents(PotionContents.of(SWIFTNESS));
    FakeItem foreign = new FakeItem(Id.minecraft("potion"), 1);
    foreign.setPotionContents(PotionContents.of(SWIFTNESS)
        .withCustomEffects(List.of(EffectInstance.of(Id.minecraft("haste"), 1_200, 0))));

    assertThat(recipe.takes(other)).isFalse();
    assertThat(recipe.takes(splash)).isFalse();
    assertThat(recipe.takes(foreign)).isFalse();
  }

  private <A extends Adaptation<?>> A original(Class<A> type) {
    return adapt.core().getAdaptServer().getSkillRegistry().getSkill("brewing").getAdaptations().stream()
        .filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
  }
}
