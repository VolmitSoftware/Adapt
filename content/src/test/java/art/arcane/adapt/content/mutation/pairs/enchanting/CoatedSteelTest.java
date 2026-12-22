package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Brewing, second ability: Coated Steel turns a potion into a weapon or armor coating. */
class CoatedSteelTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillBrewing.class));
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(REGENERATION, EffectCategory.BENEFICIAL, false);
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    bench.platform.host().effect(INSTANT_HEALTH, EffectCategory.BENEFICIAL, true);
    bench.platform.host().effect(INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private CoatedSteel learn(int level) {
    bench.ability("enchanting", "brewing", AbilitySlot.SECOND, level);
    return bench.handler("enchanting", "brewing", AbilitySlot.SECOND, CoatedSteel.class);
  }

  private static ItemRef potion(Id effect, int ticks, int amplifier) {
    return art.arcane.adapt.api.item.Potions.of(art.arcane.adapt.api.item.Potions.Type.REGULAR)
        .addEffect(EffectInstance.of(effect, ticks, amplifier)).build();
  }

  private InventoryClickEvent coat(ItemRef item, ItemRef potion) {
    return bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.CRAFTING, InventoryKind.PLAYER, 10, 10,
        SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.SWAP_WITH_CURSOR, -1, item, potion));
  }

  private ItemRef coated(ItemRef item, ItemRef potion) {
    InventoryClickEvent click = coat(item, potion);
    assertThat(click.isCancelled()).isTrue();
    return click.currentItem();
  }

  private FakeLiving zombie() {
    return MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  private void hit(LivingRef target) {
    bench.kit.hit(bench.player, (FakeLiving) target, 5D, false);
  }

  private void pulse(CoatedSteel ability) {
    ability.onTick();
  }

  @Test
  void aHarmfulCoatingAppliesOnHitAndCountsDown() {
    CoatedSteel ability = learn(1);
    ability.getConfig().hitsByLevel = new int[]{2, 2, 2};
    bench.player.inventory().setMainHand(coated(FakeItem.tool("iron_sword", 250), potion(POISON, 900, 1)));

    FakeLiving first = zombie();
    hit(first);
    assertThat(first.effect(POISON)).isNotNull();
    assertThat(first.effect(POISON).amplifier()).isEqualTo(1);
    assertThat(first.effect(POISON).durationTicks()).isEqualTo(80);

    hit(zombie());
    FakeLiving third = zombie();
    hit(third);
    assertThat(third.effect(POISON)).isNull();
  }

  @Test
  void theTopLevelHoldsTheEffectLonger() {
    learn(3);
    bench.player.inventory().setMainHand(coated(FakeItem.tool("iron_sword", 250), potion(SLOWNESS, 1800, 3)));
    FakeLiving zombie = zombie();

    hit(zombie);

    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(160);
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(3);
  }

  @Test
  void unbreakingExtendsTheHitBudget() {
    CoatedSteel ability = learn(1);
    ability.getConfig().hitsByLevel = new int[]{2, 2, 2};
    bench.player.inventory().setMainHand(coated(FakeItem.tool("iron_sword", 250).enchant("unbreaking", 3), potion(POISON, 900, 0)));

    for (int hit = 0; hit < 5; hit++) {
      FakeLiving zombie = zombie();
      hit(zombie);
      assertThat(zombie.effect(POISON)).as("hit %d", hit + 1).isNotNull();
    }
    FakeLiving sixth = zombie();
    hit(sixth);
    assertThat(sixth.effect(POISON)).isNull();
  }

  @Test
  void instantPotionsAreRefused() {
    learn(3);
    ItemRef sword = FakeItem.tool("iron_sword", 250);
    ItemRef chest = FakeItem.of("iron_chestplate");

    InventoryClickEvent harming = coat(sword, potion(INSTANT_DAMAGE, 1, 1));
    InventoryClickEvent healing = coat(chest, potion(INSTANT_HEALTH, 1, 1));

    assertThat(harming.currentItem().data().has(art.arcane.adapt.platform.data.DataKey.adapt("enchanting-coated-steel",
        art.arcane.adapt.platform.data.DataCodecs.STRING))).isFalse();
    assertThat(healing.currentItem().data().has(art.arcane.adapt.platform.data.DataKey.adapt("enchanting-coated-steel",
        art.arcane.adapt.platform.data.DataCodecs.STRING))).isFalse();
    assertThat(healing.cursor().type()).isEqualTo(Id.minecraft("potion"));
  }

  @Test
  void onlyTheNewestArmorCoatingRuns() throws InterruptedException {
    CoatedSteel ability = learn(1);
    ItemRef chest = coated(FakeItem.of("iron_chestplate"), potion(REGENERATION, 900, 0));
    Thread.sleep(5L);
    ItemRef helmet = coated(FakeItem.of("iron_helmet"), potion(SPEED, 900, 0));
    bench.player.setEquipment(EquipmentSlot.CHEST, chest);
    bench.player.setEquipment(EquipmentSlot.HEAD, helmet);

    pulse(ability);

    assertThat(bench.player.hasEffect(SPEED)).isTrue();
    assertThat(bench.player.hasEffect(REGENERATION)).isFalse();
  }

  @Test
  void aPlayerHitGetsHalfTheDuration() {
    learn(1);
    bench.player.inventory().setMainHand(coated(FakeItem.tool("iron_sword", 250), potion(POISON, 900, 0)));
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent(rival, bench.player, bench.player,
        art.arcane.adapt.platform.event.entity.DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 5D, false,
        art.arcane.adapt.platform.event.entity.FinalDamage.IDENTITY));

    assertThat(rival.effect(POISON).durationTicks()).isEqualTo(40);
  }

  @Test
  void theCoatingPausesWhileTheArmorIsOff() {
    CoatedSteel ability = learn(1);
    bench.player.setEquipment(EquipmentSlot.CHEST, coated(FakeItem.of("iron_chestplate"), potion(REGENERATION, 30, 0)));
    pulse(ability);
    assertThat(bench.player.hasEffect(REGENERATION)).isTrue();

    ItemRef off = bench.player.equipment(EquipmentSlot.CHEST);
    bench.player.setEquipment(EquipmentSlot.CHEST, FakeItem.empty());
    bench.player.inventory().setItem(5, off);
    bench.player.removeEffect(REGENERATION);
    for (int pulse = 0; pulse < 3; pulse++) {
      pulse(ability);
    }
    assertThat(bench.player.hasEffect(REGENERATION)).isFalse();

    bench.player.setEquipment(EquipmentSlot.CHEST, bench.player.inventory().item(5));
    pulse(ability);
    assertThat(bench.player.hasEffect(REGENERATION)).isTrue();

    bench.player.removeEffect(REGENERATION);
    pulse(ability);
    assertThat(bench.player.hasEffect(REGENERATION)).isFalse();
  }

  @Test
  void aCoatedHitOnYourOwnPetGivesNothing() {
    learn(3);
    bench.player.inventory().setMainHand(coated(FakeItem.tool("iron_sword", 250), potion(POISON, 900, 0)));
    FakeLiving wolf = bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 0.5D, SignatureBench.Y, 2.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());

    hit(wolf);

    assertThat(wolf.effect(POISON)).isNull();
  }
}
