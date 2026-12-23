package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.event.block.BlockReceiveGameEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EndermanAttackPlayerEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Discovery, third ability: Relic Settings sets found relics into crafted gear for their powers. */
class RelicSettingsTest {
  private static final Id IRON = Id.minecraft("iron_ingot");
  private static final Id SILENCE = Id.minecraft("silence_armor_trim_smithing_template");
  private static final Id CONDUIT = Id.minecraft("conduit_power");

  @TempDir
  Path data;

  private CraftingBench craft;
  private FakeInventory table;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillDiscovery.class, "discovery");
    table = new FakeInventory();
    craft.bench.player.openMenu(table, craft.bench.player.location());
    craft.bench.player.setLevel(30);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void anEchoShardSetsIntoACraftedHelmetAndIsUsedUp() {
    learn(1, true);
    load(new FakeItem(Id.minecraft("echo_shard"), 1), own("iron_helmet"), new FakeItem(IRON, 1));

    assertThat(prepare().result()).isNotNull();
    take();

    ItemRef helmet = takenOf("iron_helmet");
    assertThat(helmet.data().get(RelicSettings.RELIC)).isEqualTo("echo_shard");
    assertThat(table.item(0).isEmpty()).isTrue();
  }

  @Test
  void theSmithingTableTakesTheRelicsThatAreNoTemplate() {
    learn(1, true);

    RecipeSpec.Smithing recipe = (RecipeSpec.Smithing) craft.bench.platform.recipes().spec(RelicSettings.RECIPE);

    assertThat(((Ingredient.AnyOf) recipe.template()).types()).containsExactlyInAnyOrder(Id.minecraft("echo_shard"),
        Id.minecraft("heart_of_the_sea"), Id.minecraft("heavy_core"), Id.minecraft("dragon_head"));
    assertThat(((Ingredient.AnyOf) recipe.base()).types()).contains(Id.minecraft("iron_boots"))
        .doesNotContain(Id.minecraft("iron_sword"));
    assertThat(((Ingredient.AnyOf) recipe.addition()).types()).contains(IRON);
  }

  @Test
  void withoutTheAbilityTheRelicRecipeMakesNothing() {
    craft.mutateOnly();

    PrepareResultEvent prepared = craft.bench.adapt.post(new PrepareResultEvent(craft.bench.player, InventoryKind.SMITHING,
        List.of(FakeItem.of("heavy_core"), own("iron_boots"), new FakeItem(IRON, 1)), FakeItem.of("heart_of_the_sea")));

    assertThat(prepared.result().isEmpty()).isTrue();
  }

  @Test
  void takingASetPieceFiresThoughTheTablePreparesAgainWhileItsSlotsEmpty() {
    FakeContainer smithing = new FakeContainer(4) {
      @Override
      public void setItem(int slot, ItemRef item) {
        super.setItem(slot, item);
        if (slot < 3) {
          craft.bench.adapt.post(new PrepareResultEvent(craft.bench.player, InventoryKind.SMITHING,
              List.of(item(0), item(1), item(2)), null));
        }
      }
    };
    craft.bench.player.openMenu(smithing, craft.bench.player.location());
    learn(1, true);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.RELIC_SETTINGS);
    smithing.setItem(0, FakeItem.of("heavy_core"));
    smithing.setItem(1, own("iron_boots"));
    smithing.setItem(2, new FakeItem(IRON, 1));

    take();

    assertThat(takenOf("iron_boots").data().get(RelicSettings.RELIC)).isEqualTo("heavy_core");
    assertThat(cues).hasSize(1);
  }

  @Test
  void aPieceSomeoneElseMadeIsRefused() {
    learn(3, true);
    load(new FakeItem(Id.minecraft("echo_shard"), 1), FakeItem.tool("iron_helmet", 165), new FakeItem(IRON, 1));

    assertThat(prepare().result()).isNull();
  }

  @Test
  void withoutGrandArtisanNothingIsSet() {
    learn(3, false);
    load(new FakeItem(Id.minecraft("echo_shard"), 1), own("iron_helmet"), new FakeItem(IRON, 1));

    assertThat(prepare().result()).isNull();
  }

  @Test
  void aRelicIntoTheWrongPieceIsRefused() {
    learn(3, true);
    load(new FakeItem(Id.minecraft("heavy_core"), 1), own("iron_helmet"), new FakeItem(IRON, 1));

    assertThat(prepare().result()).isNull();
  }

  @Test
  void aCopiedSilenceTemplateIsRefused() {
    learn(3, true);
    load(new FakeItem(SILENCE, 1), own("iron_leggings"), new FakeItem(IRON, 1));

    assertThat(prepare().result()).isNull();
  }

  @Test
  void aLootedSilenceTemplateIsAccepted() {
    learn(3, true);
    PlayerLootGenerateEvent loot = new PlayerLootGenerateEvent(craft.bench.player, craft.bench.player.location());
    loot.setLoot(Id.minecraft("chests/ancient_city"), List.of(new FakeItem(SILENCE, 1)));
    craft.bench.adapt.post(loot);

    load(loot.loot().getFirst(), own("iron_leggings"), new FakeItem(IRON, 1));

    assertThat(prepare().result()).isNotNull();
  }

  @Test
  void aSilenceTemplateBrushedFromSuspiciousSandIsAccepted() {
    learn(3, true);
    brush();
    ItemEntityRef find = craft.bench.world.dropItem(new Vec3(2.5D, 61.2D, 2.5D), new FakeItem(SILENCE, 1));
    craft.bench.adapt.post(new ItemSpawnEvent(find, find.location()));

    load(find.item(), own("iron_leggings"), new FakeItem(IRON, 1));

    assertThat(prepare().result()).isNotNull();
  }

  @Test
  void aCopiedTemplateThrownBesideABrushStaysUnfound() {
    learn(3, true);
    brush();
    ItemEntityRef copy = craft.bench.world.dropItem(new Vec3(2.5D, 61.2D, 2.5D), new FakeItem(SILENCE, 1));
    copy.setThrower(craft.bench.player.uuid());
    craft.bench.adapt.post(new ItemSpawnEvent(copy, copy.location()));

    load(copy.item(), own("iron_leggings"), new FakeItem(IRON, 1));

    assertThat(prepare().result()).isNull();
  }

  @Test
  void theFirstLevelAllowsOneSetting() {
    learn(1, true);
    wear(EquipmentSlot.HEAD, "iron_helmet", "echo_shard");
    load(new FakeItem(Id.minecraft("heavy_core"), 1), own("iron_boots"), new FakeItem(IRON, 1));

    assertThat(prepare().result()).isNull();
  }

  @Test
  void theSecondLevelAllowsASecondSetting() {
    learn(2, true);
    wear(EquipmentSlot.HEAD, "iron_helmet", "echo_shard");
    load(new FakeItem(Id.minecraft("heavy_core"), 1), own("iron_boots"), new FakeItem(IRON, 1));

    assertThat(prepare().result()).isNotNull();
  }

  @Test
  void theEchoShardSilencesSculkAndDarknessWhileWornOnly() {
    learn(1, true);
    wear(EquipmentSlot.HEAD, "iron_helmet", "echo_shard");

    assertThat(vibration().isCancelled()).isTrue();
    assertThat(effect(Id.minecraft("darkness"), EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD).isCancelled()).isTrue();

    craft.bench.player.inventory().setArmor(EquipmentSlot.HEAD, FakeItem.empty());

    assertThat(vibration().isCancelled()).isFalse();
  }

  @Test
  void theHeavyCoreStopsKnockback() {
    learn(1, true);
    wear(EquipmentSlot.FEET, "iron_boots", "heavy_core");

    assertThat(knockback(EntityKnockbackEvent.Cause.EXPLOSION).isCancelled()).isTrue();
    assertThat(knockback(EntityKnockbackEvent.Cause.ENTITY_ATTACK).isCancelled()).isTrue();
  }

  @Test
  void theDragonHeadTurnsEndermenAndShulkerLevitation() {
    learn(1, true);
    wear(EquipmentSlot.HEAD, "iron_helmet", "dragon_head");
    FakeMob enderman = new FakeMob(Id.minecraft("enderman"), new Loc(craft.bench.world, 0.5D, 61D, 8.5D));

    EndermanAttackPlayerEvent gaze = craft.bench.adapt.post(new EndermanAttackPlayerEvent(enderman, craft.bench.player, true));

    assertThat(gaze.isCancelled()).isTrue();
    assertThat(effect(Id.minecraft("levitation"), EntityPotionEffectEvent.Cause.ATTACK).isCancelled()).isTrue();
  }

  @Test
  void theSilenceSettingHalvesHowFarMobsNotice() {
    learn(1, true);
    wear(EquipmentSlot.LEGS, "iron_leggings", "silence");
    FakeMob far = mob(12.5D);
    FakeMob near = mob(6.5D);

    assertThat(target(far).isCancelled()).isTrue();
    assertThat(target(near).isCancelled()).isFalse();
  }

  @Test
  void theEyeSettingMakesPearlsFree() {
    learn(1, true);
    wear(EquipmentSlot.CHEST, "iron_chestplate", "eye");

    EntityDamageEvent landing = craft.bench.adapt.post(new EntityDamageEvent(craft.bench.player, DamageCause.FALL,
        Id.minecraft("ender_pearl"), 5D, FinalDamage.IDENTITY));

    assertThat(landing.isCancelled()).isTrue();
  }

  @Test
  void theHeartOfTheSeaGivesConduitPowerInWaterAndTakesItBackOnUnequip() {
    RelicSettings relics = learn(1, true);
    wear(EquipmentSlot.CHEST, "iron_chestplate", "heart_of_the_sea");
    craft.bench.player.setInWater(true);

    relics.tide(craft.bench.player);
    assertThat(craft.bench.player.effect(CONDUIT)).isNotNull();

    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.empty());
    relics.tide(craft.bench.player);

    assertThat(craft.bench.player.effect(CONDUIT)).isNull();
  }

  @Test
  void twoEyeSettingsGiveOneTraitAndFillTheSettings() {
    RelicSettings relics = learn(2, true);
    wear(EquipmentSlot.HEAD, "iron_helmet", "eye");
    wear(EquipmentSlot.CHEST, "iron_chestplate", "eye");
    wear(EquipmentSlot.FEET, "iron_boots", "heavy_core");

    assertThat(relics.active(craft.bench.player)).containsExactly(RelicSettings.Relic.EYE);
    assertThat(knockback(EntityKnockbackEvent.Cause.ENTITY_ATTACK).isCancelled()).isFalse();
  }

  @Test
  void theStatsAreTheSettingsAndTheSilenceShare() {
    RelicSettings relics = learn(1, true);
    StatLines stats = new StatLines();

    relics.addSignatureStats(1, stats);

    assertThat(stats.lines()).hasSize(2);
  }

  private RelicSettings learn(int level, boolean artisan) {
    RelicSettings relics = craft.ability(AbilitySlot.THIRD, level, RelicSettings.class);
    if (artisan) {
      craft.bench.upgrade("crafting", GrandArtisan.class, 1);
    }
    return relics;
  }

  private ItemRef own(String type) {
    ItemRef piece = FakeItem.tool(type, 200);
    Forging.stamp(piece, craft.bench.player);
    return piece;
  }

  private void wear(EquipmentSlot slot, String type, String relic) {
    ItemRef piece = own(type);
    piece.data().set(RelicSettings.RELIC, relic);
    craft.bench.player.inventory().setArmor(slot, piece);
  }

  private void load(ItemRef template, ItemRef gear, ItemRef material) {
    table.setItem(0, template);
    table.setItem(1, gear);
    table.setItem(2, material);
  }

  private PrepareResultEvent prepare() {
    return craft.bench.adapt.post(new PrepareResultEvent(craft.bench.player, InventoryKind.SMITHING,
        List.of(table.item(0), table.item(1), table.item(2)), null));
  }

  private InventoryClickEvent take() {
    return craft.bench.adapt.post(new InventoryClickEvent(craft.bench.player, InventoryKind.SMITHING, InventoryKind.SMITHING,
        3, 3, SlotKind.RESULT, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, table.item(3), FakeItem.empty()));
  }

  private ItemRef takenOf(String type) {
    int slot = craft.bench.player.inventory().first(Id.minecraft(type));
    assertThat(slot).as("set piece handed over").isNotNegative();
    return craft.bench.player.inventory().item(slot);
  }

  private void brush() {
    craft.bench.adapt.post(new BlockBrushEvent(craft.bench.player, craft.bench.world.blockAt(2, 61, 2),
        FakeBlockState.of("sand")));
  }

  private BlockReceiveGameEvent vibration() {
    return craft.bench.adapt.post(new BlockReceiveGameEvent(craft.bench.world.blockAt(3, 61, 3),
        Id.minecraft("step"), craft.bench.player));
  }

  private EntityPotionEffectEvent effect(Id type, EntityPotionEffectEvent.Cause cause) {
    return craft.bench.adapt.post(new EntityPotionEffectEvent(craft.bench.player, type, null,
        EffectInstance.of(type, 200, 0), EntityPotionEffectEvent.Action.ADDED, cause));
  }

  private EntityKnockbackEvent knockback(EntityKnockbackEvent.Cause cause) {
    return craft.bench.adapt.post(new EntityKnockbackEvent(craft.bench.player, cause, new Vec3(0.4D, 0.3D, 0D)));
  }

  private FakeMob mob(double z) {
    FakeMob mob = new FakeMob(Id.minecraft("zombie"), new Loc(craft.bench.world, 0.5D, 61D, z));
    mob.setAttributeBase(Attributes.FOLLOW_RANGE, 16D);
    return mob;
  }

  private EntityTargetEvent target(FakeMob mob) {
    return craft.bench.adapt.post(new EntityTargetEvent(mob, craft.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
