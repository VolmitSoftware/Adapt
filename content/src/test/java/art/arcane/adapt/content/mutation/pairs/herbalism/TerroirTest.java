package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Discovery, first ability: Terroir stamps foraged food with its biome and wards its dangers. */
class TerroirTest {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Id WATER_BREATHING = Id.minecraft("water_breathing");
  private static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");
  private static final Id DARKNESS = Id.minecraft("darkness");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOW_FALLING = Id.minecraft("slow_falling");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id BERRIES = Id.minecraft("sweet_berries");
  private static final String BIOME_COUNT = "discovery.trailblazer.biomes";
  private static final int X = 3;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Terroir terroir;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillDiscovery.class));
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    for (Id effect : List.of(FIRE_RESISTANCE, WATER_BREATHING, DOLPHINS_GRACE, NIGHT_VISION, SLOW_FALLING, REGENERATION)) {
      bench.platform.host().effect(effect, EffectCategory.BENEFICIAL, false);
    }
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(DARKNESS, EffectCategory.HARMFUL, false);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    bench.close();
  }

  @Test
  void onlyNaturalForagedDropsAreStamped() {
    learn(1);
    ItemRef berries = forage("sweet_berry_bush", "snowy_taiga", BERRIES, false).get(0).item();
    ItemRef leafApple = forage("oak_leaves", "plains", Id.minecraft("apple"), false).get(0).item();
    ItemRef carrot = forage("carrots", "plains", Id.minecraft("carrot"), false).get(0).item();
    ItemRef wrongSource = forage("oak_log", "plains", Id.minecraft("apple"), false).get(0).item();

    assertThat(stamped(berries)).isTrue();
    assertThat(stamped(leafApple)).isTrue();
    assertThat(stamped(carrot)).isFalse();
    assertThat(stamped(wrongSource)).isFalse();
  }

  @Test
  void placedAndBoneMealedPlantsGiveNoStamp() {
    learn(1);

    List<ItemEntityRef> placed = forage("sweet_berry_bush", "snowy_taiga", BERRIES, true);
    List<ItemEntityRef> grown = bonemealed("sweet_berry_bush", "snowy_taiga", BERRIES);

    assertThat(stamped(placed.get(0).item())).isFalse();
    assertThat(stamped(grown.get(0).item())).isFalse();
  }

  @Test
  void withoutTheAbilityNothingIsStamped() {
    ItemRef berries = forage("sweet_berry_bush", "snowy_taiga", BERRIES, false).get(0).item();

    assertThat(stamped(berries)).isFalse();
  }

  @Test
  void desertFoodGivesFireResistanceForTheWardLength() {
    learn(1);

    eat("sweet_berry_bush", "desert");

    assertThat(bench.player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(3600);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void snowyFoodStopsFreezingAndSwampFoodStopsPoison() {
    learn(3);
    eat("sweet_berry_bush", "snowy_taiga");
    eat("sweet_berry_bush", "swamp");

    EntityDamageEvent freeze = damage(DamageCause.FREEZE, 1D);
    EntityPotionEffectEvent poison = effectEvent(POISON);

    assertThat(freeze.isCancelled()).isTrue();
    assertThat(poison.isCancelled()).isTrue();
  }

  @Test
  void waterFoodGivesBreathingAndGrace() {
    learn(1);

    eat("sweet_berry_bush", "warm_ocean");

    assertThat(bench.player.hasEffect(WATER_BREATHING)).isTrue();
    assertThat(bench.player.hasEffect(DOLPHINS_GRACE)).isTrue();
  }

  @Test
  void darkFoodGivesNightVisionAndStopsDarkness() {
    learn(1);

    eat("sweet_berry_bush", "deep_dark");

    assertThat(bench.player.hasEffect(NIGHT_VISION)).isTrue();
    assertThat(effectEvent(DARKNESS).isCancelled()).isTrue();
  }

  @Test
  void mountainFoodForgivesFallsUnderEightBlocks() {
    learn(1);
    eat("sweet_berry_bush", "windswept_hills");

    assertThat(damage(DamageCause.FALL, 5D).isCancelled()).isTrue();
    assertThat(damage(DamageCause.FALL, 6D).isCancelled()).isFalse();
  }

  @Test
  void endFoodGivesSlowFallingAndGroveFoodTwentySecondsOfRegeneration() {
    learn(2);

    eat("sweet_berry_bush", "end_highlands");
    eat("sweet_berry_bush", "meadow");

    assertThat(bench.player.hasEffect(SLOW_FALLING)).isTrue();
    assertThat(bench.player.effect(REGENERATION).durationTicks()).isEqualTo(400);
  }

  @Test
  void aWardAgainstOneBiomeDoesNotStopAnotherHazard() {
    learn(1);
    eat("sweet_berry_bush", "desert");

    assertThat(damage(DamageCause.FREEZE, 1D).isCancelled()).isFalse();
    assertThat(effectEvent(POISON).isCancelled()).isFalse();
  }

  @Test
  void unstampedFoodGivesNoWard() {
    learn(1);

    eatItem(new FakeItem(BERRIES, 1));

    assertThat(bench.player.hasEffect(FIRE_RESISTANCE)).isFalse();
    assertThat(terroir.held(bench.player)).isZero();
  }

  @Test
  void levelOneHoldsOneWardAndLevelThreeHoldsThree() {
    learn(1);
    eat("sweet_berry_bush", "desert");
    bench.advance(1);
    eat("sweet_berry_bush", "warm_ocean");
    assertThat(terroir.held(bench.player)).isEqualTo(1);
    assertThat(terroir.warded(bench.player, Terroir.Ward.FIRE)).isFalse();
    assertThat(terroir.warded(bench.player, Terroir.Ward.TIDE)).isTrue();

    bench.close();
    start();
    learn(3);
    eat("sweet_berry_bush", "desert");
    bench.advance(1);
    eat("sweet_berry_bush", "warm_ocean");
    bench.advance(1);
    eat("sweet_berry_bush", "swamp");
    bench.advance(1);
    eat("sweet_berry_bush", "deep_dark");
    assertThat(terroir.held(bench.player)).isEqualTo(3);
    assertThat(terroir.warded(bench.player, Terroir.Ward.FIRE)).isFalse();
    assertThat(terroir.warded(bench.player, Terroir.Ward.SHADOW)).isTrue();
  }

  @Test
  void theSameBiomeRefreshesInsteadOfStacking() {
    learn(3);
    eat("sweet_berry_bush", "desert");
    bench.advance(1200);
    eat("sweet_berry_bush", "desert");

    assertThat(terroir.held(bench.player)).isEqualTo(1);
    bench.advance(3000);
    assertThat(terroir.warded(bench.player, Terroir.Ward.FIRE)).isTrue();
  }

  @Test
  void aWardEndsWhenItsTimeRunsOut() {
    learn(1);
    eat("sweet_berry_bush", "snowy_taiga");

    bench.advance(3601);

    assertThat(damage(DamageCause.FREEZE, 1D).isCancelled()).isFalse();
  }

  @Test
  void eachVisitedBiomeAddsTenSecondsUpToTwoMinutes() {
    learn(1);
    profile().addStat(BIOME_COUNT, 5);
    eat("sweet_berry_bush", "desert");
    assertThat(bench.player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(3600 + 5 * 200);

    profile().addStat(BIOME_COUNT, 100);
    eat("sweet_berry_bush", "desert");
    assertThat(bench.player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(3600 + 2400);
  }

  @Test
  void deathEndsEveryWard() {
    learn(1);
    eat("sweet_berry_bush", "snowy_taiga");

    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.ENTITY_ATTACK, new ArrayList<>(),
        0, false, false, 0, 0, 0));

    assertThat(terroir.held(bench.player)).isZero();
  }

  @Test
  void snowAndIceRunsAtSpeedWhileFrostWarded() {
    learn(1);
    bench.platform.host().effect(Id.minecraft("speed"), EffectCategory.BENEFICIAL, false);
    eat("sweet_berry_bush", "frozen_river");
    bench.world.set(0, SignatureBench.Y, 0, "snow");

    terroir.onTick();

    assertThat(bench.player.hasEffect(Id.minecraft("speed"))).isTrue();
  }

  @Test
  void mushroomStewKeepsTheBiomeOfItsForagedMushrooms() {
    learn(1);
    ItemRef mushroom = forage("red_mushroom", "swamp", Id.minecraft("red_mushroom"), false).get(0).item();
    ItemRef stew = new FakeItem(Id.minecraft("mushroom_stew"), 1);
    List<ItemRef> matrix = List.of(mushroom, new FakeItem(Id.minecraft("bowl"), 1));

    bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, stew, FakeItem.empty(), Id.minecraft("mushroom_stew"),
        CraftItemEvent.RecipeKind.SHAPELESS, matrix));

    assertThat(stamped(stew)).isFalse();
    ItemRef made = new FakeItem(Id.minecraft("mushroom_stew"), 1);
    CraftItemEvent craft = bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0,
        ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, made, FakeItem.empty(), Id.minecraft("mushroom_stew"),
        CraftItemEvent.RecipeKind.SHAPELESS, matrix));
    assertThat(stamped(craft.currentItem())).isTrue();

    eatItem(craft.currentItem());
    assertThat(terroir.warded(bench.player, Terroir.Ward.MARSH)).isTrue();
  }

  private void learn(int level) {
    bench.ability("herbalism", "discovery", AbilitySlot.FIRST, level);
    bench.upgrade("discovery", ExplorersLuck.class, 1);
    terroir = bench.handler("herbalism", "discovery", AbilitySlot.FIRST, Terroir.class);
  }

  private PlayerProfile profile() {
    return AdaptApi.players().find(bench.player).orElseThrow();
  }

  private static boolean stamped(ItemRef item) {
    return item.data().keys().stream().anyMatch((Id key) -> key.path().contains("terroir_biome"));
  }

  private List<ItemEntityRef> forage(String sourceBlock, String biome, Id food, boolean placed) {
    BlockRef block = spyBlock(sourceBlock, biome);
    if (placed) {
      XpProvenance.recordPlacement(block, bench.player);
    }
    return drop(block, food);
  }

  private List<ItemEntityRef> bonemealed(String sourceBlock, String biome, Id food) {
    BlockRef block = spyBlock(sourceBlock, biome);
    XpProvenance.recordBonemeal(block);
    return drop(block, food);
  }

  private BlockRef spyBlock(String sourceBlock, String biome) {
    BlockRef real = bench.world.set(X, SignatureBench.Y, 0, sourceBlock).blockAt(X, SignatureBench.Y, 0);
    BlockRef spy = Mockito.spy(real);
    Mockito.doReturn(Id.minecraft(biome)).when(spy).biome();
    return spy;
  }

  private List<ItemEntityRef> drop(BlockRef block, Id food) {
    List<ItemEntityRef> items = new ArrayList<>(List.of(new FakeItemEntity(
        Loc.of(bench.world, new BlockPos(X, SignatureBench.Y, 0)), new FakeItem(food, 2))));
    BlockDropItemEvent event = bench.adapt.post(new BlockDropItemEvent(bench.player, block, block.state(), items));
    return event.items();
  }

  /** Forages berries from a natural bush in {@code biome} and eats them. */
  private void eat(String sourceBlock, String biome) {
    ItemRef food = forage(sourceBlock, biome, BERRIES, false).get(0).item();
    assertThat(stamped(food)).isTrue();
    eatItem(food);
  }

  private void eatItem(ItemRef item) {
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, item, Hand.MAIN_HAND, null));
  }

  private EntityDamageEvent damage(DamageCause cause, double amount) {
    return bench.adapt.post(new EntityDamageEvent(bench.player, cause, Id.minecraft(cause.name().toLowerCase()), amount,
        FinalDamage.IDENTITY));
  }

  private EntityPotionEffectEvent effectEvent(Id type) {
    return bench.adapt.post(new EntityPotionEffectEvent(bench.player, type, null, EffectInstance.of(type, 200, 0),
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.ATTACK));
  }
}
