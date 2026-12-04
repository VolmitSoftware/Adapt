package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.BrewMarks;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brews remember who brewed them, the cloud of a lingering brew does too, and a stamp never stops a potion counting as a recipe's base. */
class BrewStampTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private BlockRef stand;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillNether.class));
    BrewTestKit.registries(bench.platform);
    stand = bench.world.set(0, SignatureBench.Y, 0, "brewing_stand").blockAt(0, SignatureBench.Y, 0);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aFinishedBrewAtAnOwnedStandIsStampedWithTheOwnerButAPlainBaseIsNot() {
    BlockOwners.setOwner(stand, bench.player.uuid());
    List<ItemRef> results = new ArrayList<>(List.of(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")),
        Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward"))));

    BrewEvent brew = bench.adapt.post(new BrewEvent(stand, FakeItem.of("sugar"), List.of(), results, 10, 0));

    assertThat(Brews.brewedBy(brew.results().get(0), bench.player)).isTrue();
    assertThat(Brews.brewer(brew.results().get(1))).isNull();
  }

  @Test
  void aStandWithoutAnOwnerStampsNothing() {
    List<ItemRef> results = new ArrayList<>(List.of(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"))));

    BrewEvent brew = bench.adapt.post(new BrewEvent(stand, FakeItem.of("sugar"), List.of(), results, 10, 0));

    assertThat(Brews.brewer(brew.results().get(0))).isNull();
  }

  @Test
  void aLingeringBrewStampsItsCloud() {
    ItemRef potion = BrewTestKit.brewed(bench.player, Potions.Type.LINGERING, "poison");
    FakeProjectile thrown = new FakeProjectile(Id.minecraft("lingering_potion"), bench.player.location());
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), bench.player.location()));

    bench.adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));

    assertThat(Brews.cloudBrewer(cloud)).isEqualTo(bench.player.uuid());
  }

  @Test
  void aStampedPotionPlacedInABottleSlotKeepsItsStamp() {
    ItemRef potion = BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness");

    InventoryClickEvent click = bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.BREWING,
        InventoryKind.BREWING, 0, 0, SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PLACE_ALL, -1,
        FakeItem.empty(), potion));

    assertThat(Brews.brewer(click.cursor())).isEqualTo(bench.player.uuid());
  }

  @Test
  void aStampedCustomPotionStillCountsAsTheBaseOfARecipeBrewedFromIt() {
    ItemRef base = Potions.of(Potions.Type.REGULAR).addEffect(EffectInstance.of(Id.minecraft("haste"), 1_200, 0)).build();
    ItemRef other = Potions.of(Potions.Type.REGULAR).addEffect(EffectInstance.of(Id.minecraft("speed"), 1_200, 0)).build();
    BrewingRecipe recipe = new BrewingRecipe(Id.adapt("brewing-stamped-base"), Id.minecraft("amethyst_block"), base,
        other, 400, 20);
    ItemRef stamped = base.copy();
    Brews.stamp(stamped, bench.player.uuid());
    ItemRef stampedOther = other.copy();
    Brews.stamp(stampedOther, bench.player.uuid());

    assertThat(recipe.takes(stamped)).isTrue();
    assertThat(Brews.brewer(BrewMarks.unmarked(stamped))).isNull();
    assertThat(Brews.brewer(stamped)).isEqualTo(bench.player.uuid());
    assertThat(recipe.takes(stampedOther)).isFalse();
  }
}
