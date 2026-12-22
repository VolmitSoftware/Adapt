package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.adaptation.crafting.upgraded.Unmaker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeClouds;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Crafting, third ability: Mosaic Flask bursts each grid cell where it lay in the grid. */
class MosaicFlaskTest {
  private static final double Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillCrafting.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private boolean mutated;

  private void learn(int level) {
    if (mutated) {
      bench.kit.learn("brewing", "crafting", AbilitySlot.THIRD, level);
    } else {
      bench.ability("brewing", "crafting", AbilitySlot.THIRD, level);
      mutated = true;
    }
  }

  private ItemRef splash(String vanilla) {
    return BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, vanilla);
  }

  /** A 3x3 grid with {@code cells} placed at their slot indices (row by row) and the rest empty. */
  private static List<ItemRef> grid(Object... slotsAndItems) {
    List<ItemRef> cells = new ArrayList<>();
    for (int index = 0; index < 9; index++) {
      cells.add(FakeItem.empty());
    }
    for (int index = 0; index < slotsAndItems.length; index += 2) {
      cells.set((Integer) slotsAndItems[index], (ItemRef) slotsAndItems[index + 1]);
    }
    return cells;
  }

  private static int filled(List<ItemRef> grid) {
    return (int) grid.stream().filter((ItemRef cell) -> !cell.isEmpty()).count();
  }

  private ItemRef prepare(List<ItemRef> grid) {
    return bench.adapt.post(new PrepareItemCraftEvent(bench.player, grid, MosaicFlask.recipe(filled(grid)),
        CraftItemEvent.RecipeKind.SHAPELESS, false, FakeItem.of("splash_potion"))).result();
  }

  private PotionSplashEvent toss(PlayerRef thrower, ItemRef flask, Vec3 velocity) {
    FakeProjectile thrown = new FakeProjectile(flask.type(), new Loc(bench.world, 0.5D, Y, 0.5D));
    thrown.setShooter(thrower);
    thrown.setItem(flask);
    thrown.setVelocity(velocity);
    bench.world.add(thrown);
    PotionSplashEvent splash = bench.adapt.post(new PotionSplashEvent(thrown, flask, Brews.effects(flask), new LinkedHashMap<>()));
    bench.advance(1);
    return splash;
  }

  private FakeLiving zombie(double x, double z) {
    return MutationKit.zombie(bench.world, x, Y, z);
  }

  @Test
  void theGridLayoutLandsTurnedToTheThrow() {
    learn(1);
    ItemRef flask = prepare(grid(1, splash("slowness"), 7, splash("poison")));
    FakeLiving ahead = zombie(3.5D, 0.5D);
    FakeLiving behind = zombie(-2.5D, 0.5D);

    PotionSplashEvent splash = toss(bench.player, flask, new Vec3(0.8D, -0.2D, 0D));

    assertThat(splash.isCancelled()).isTrue();
    assertThat(ahead.effect(BrewTestKit.SLOWNESS)).isNotNull();
    assertThat(ahead.effect(BrewTestKit.POISON)).isNull();
    assertThat(behind.effect(BrewTestKit.POISON)).isNotNull();
    assertThat(behind.effect(BrewTestKit.SLOWNESS)).isNull();
  }

  @Test
  void aThrowAlongTheOtherAxisTurnsTheLayoutWithIt() {
    learn(1);
    ItemRef flask = prepare(grid(1, splash("slowness"), 7, splash("poison")));
    FakeLiving ahead = zombie(0.5D, 3.5D);
    FakeLiving side = zombie(3.5D, 0.5D);

    toss(bench.player, flask, new Vec3(0D, -0.2D, 0.8D));

    assertThat(ahead.effect(BrewTestKit.SLOWNESS)).isNotNull();
    assertThat(side.effect(BrewTestKit.SLOWNESS)).isNull();
  }

  @Test
  void theTopLevelSpacesCellsFiveBlocksApart() {
    learn(3);
    ItemRef flask = prepare(grid(1, splash("slowness"), 7, splash("poison")));
    FakeLiving ahead = zombie(5.5D, 0.5D);

    toss(bench.player, flask, new Vec3(0.8D, -0.2D, 0D));

    assertThat(ahead.effect(BrewTestKit.SLOWNESS)).isNotNull();
  }

  @Test
  void cellCountIsCappedByLevel() {
    learn(1);
    List<ItemRef> four = grid(0, splash("slowness"), 1, splash("slowness"), 2, splash("poison"), 4, splash("poison"));
    assertThat(prepare(four).isEmpty()).isTrue();
    assertThat(prepare(grid(0, splash("slowness"), 1, splash("slowness"), 2, splash("poison"))).isEmpty()).isFalse();

    learn(2);
    assertThat(prepare(four).isEmpty()).isFalse();
  }

  @Test
  void potionsSomeoneElseBrewedAndDrinkableOnesAreRefused() {
    learn(3);
    FakePlayer other = bench.platform.player("Other", 4.5D, Y, 0.5D);
    ItemRef theirs = BrewTestKit.brewed(other, Potions.Type.SPLASH, "poison");
    ItemRef drink = BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison");

    assertThat(prepare(grid(0, splash("slowness"), 1, theirs)).isEmpty()).isTrue();
    assertThat(prepare(grid(0, splash("slowness"), 1, drink)).isEmpty()).isTrue();
  }

  @Test
  void theCraftHandsOverTheFlaskWhichNeverRefundsOrUncrafts() {
    learn(1);
    List<ItemRef> grid = grid(0, splash("slowness"), 1, splash("poison"));

    CraftItemEvent craft = bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, FakeItem.of("splash_potion"), FakeItem.empty(), MosaicFlask.recipe(2),
        CraftItemEvent.RecipeKind.SHAPELESS, grid));

    assertThat(craft.isCancelled()).isFalse();
    assertThat(MosaicFlask.isFlask(craft.currentItem())).isTrue();
    assertThat(GrandArtisan.refundRefused(craft.currentItem())).isTrue();
    assertThat(Unmaker.intercepted(bench.player, craft.currentItem())).isTrue();
  }

  @Test
  void anInstantEffectReachesACreatureOncePerFlask() {
    learn(1);
    ItemRef flask = prepare(grid(3, splash("healing"), 4, splash("healing")));
    FakeLiving cow = bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 0.5D, Y, -1.0D)));
    cow.setHealth(10D);

    toss(bench.player, flask, new Vec3(0.8D, -0.2D, 0D));

    assertThat(cow.health()).isEqualTo(14D);
  }

  @Test
  void lingeringCellsLeaveTheirOwnClouds() {
    learn(1);
    try (FakeClouds clouds = FakeClouds.install()) {
      ItemRef first = BrewTestKit.brewed(bench.player, Potions.Type.LINGERING, "regeneration");
      ItemRef second = BrewTestKit.brewed(bench.player, Potions.Type.LINGERING, "swiftness");
      ItemRef flask = prepare(grid(3, first, 5, second));

      toss(bench.player, flask, new Vec3(0.8D, -0.2D, 0D));

      assertThat(clouds.spawned()).hasSize(2);
    }
  }

  @Test
  void playersNeverGetMoreThanTheVanillaAmplifier() {
    learn(1);
    ItemRef strong = BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(BrewTestKit.STRENGTH, 1800, 2));
    ItemRef flask = prepare(grid(1, strong, 7, splash("slowness")));
    FakePlayer friend = bench.platform.player("Friend", 3.5D, Y, 0.5D);
    FakeLiving zombie = zombie(3.5D, 1.5D);

    toss(bench.player, flask, new Vec3(0.8D, -0.2D, 0D));

    assertThat(friend.effect(BrewTestKit.STRENGTH).amplifier()).isEqualTo(1);
    assertThat(zombie.effect(BrewTestKit.STRENGTH).amplifier()).isEqualTo(2);
  }

  @Test
  void aFlaskThrownWithoutTheAbilityDoesNothing() {
    learn(1);
    ItemRef flask = prepare(grid(1, splash("slowness"), 7, splash("poison")));
    FakePlayer stranger = bench.platform.player("Stranger", -6.5D, Y, 0.5D);
    FakeLiving ahead = zombie(3.5D, 0.5D);

    PotionSplashEvent splash = toss(stranger, flask, new Vec3(0.8D, -0.2D, 0D));

    assertThat(splash.isCancelled()).isTrue();
    assertThat(ahead.effects()).isEmpty();
  }

  @Test
  void theBreakPlaysItsCue() {
    learn(1);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.MOSAIC_FLASK);
    ItemRef flask = prepare(grid(1, splash("slowness"), 7, splash("poison")));

    toss(bench.player, flask, new Vec3(0.8D, -0.2D, 0D));

    assertThat(cues).hasSize(1);
  }
}
