package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Axes, third ability: Unmaking Blow tears the best armor off a fully shredded creature. */
class UnmakingBlowTest {
  private static final Id CHESTPLATE = Id.minecraft("iron_chestplate");

  @TempDir
  Path data;

  private CraftingBench craft;
  private SunderingCleave cleave;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAxes.class, "axes");
    craft.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aBlowAtFullShredTearsTheChestplateOffAndHitsFourHarder() {
    learn(1);
    FakeLiving zombie = armored();
    shred(zombie);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.UNMAKING_BLOW);

    double damage = craft.bench.kit.hit(craft.bench.player, zombie, 10D, false).damage();

    assertThat(damage).isEqualTo(14D);
    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(zombie.equipment(EquipmentSlot.HEAD).isEmpty()).isFalse();
    assertThat(cues).hasSize(1);
  }

  @Test
  void theTopLevelHitsEightHarder() {
    learn(3);
    FakeLiving zombie = armored();
    shred(zombie);

    assertThat(craft.bench.kit.hit(craft.bench.player, zombie, 10D, false).damage()).isEqualTo(18D);
  }

  @Test
  void aFullSunderShredAlsoCounts() {
    craft.ability(AbilitySlot.THIRD, 1, UnmakingBlow.class);
    craft.learn("axes", "axe/sunder", 1, AxeSunder.class);
    FakeLiving zombie = armored();
    AxeSunder.shredFully(craft.bench.registry.getSkill("axes"), craft.bench.player, zombie);

    assertThat(craft.bench.kit.hit(craft.bench.player, zombie, 10D, false).damage()).isEqualTo(14D);
    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
  }

  @Test
  void nothingHappensBelowFullShred() {
    learn(3);
    FakeLiving zombie = armored();

    assertThat(craft.bench.kit.hit(craft.bench.player, zombie, 10D, false).damage()).isEqualTo(10D);
    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isFalse();
  }

  @Test
  void theTornPieceDropsAtItsSlotChance() {
    learn(1);
    FakeLiving zombie = armored();
    zombie.setEquipmentDropChance(EquipmentSlot.CHEST, 2F);
    shred(zombie);

    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);

    assertThat(dropped(CHESTPLATE)).isEqualTo(1);
  }

  @Test
  void aPieceWithNoDropChanceIsGoneForGood() {
    learn(1);
    FakeLiving zombie = armored();
    zombie.setEquipmentDropChance(EquipmentSlot.CHEST, 0F);
    shred(zombie);

    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(dropped(CHESTPLATE)).isZero();
  }

  @Test
  void aSpawnerMobNeverDropsItsPiece() {
    learn(1);
    FakeLiving zombie = armored();
    zombie.setEquipmentDropChance(EquipmentSlot.CHEST, 2F);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);
    shred(zombie);

    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isTrue();
    assertThat(dropped(CHESTPLATE)).isZero();
  }

  @Test
  void aPlayerKeepsThePieceAndLosesTheConfiguredShareOfIt() {
    learn(1);
    FakePlayer victim = craft.bench.platform.player("Victim", 0.5D, 61D, 1.5D);
    victim.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240));
    shred(victim);

    double damage = craft.bench.kit.hit(craft.bench.player, victim, 10D, false).damage();

    ItemRef chest = victim.inventory().armor(EquipmentSlot.CHEST);
    assertThat(damage).isEqualTo(12D);
    assertThat(chest.type()).isEqualTo(CHESTPLATE);
    assertThat(chest.damage()).isEqualTo(20);
  }

  @Test
  void aBossOnlyTakesTheBonusDamage() {
    learn(1);
    FakeLiving boss = armored();
    boss.trait(EntityTrait.BOSS);
    shred(boss);

    assertThat(craft.bench.kit.hit(craft.bench.player, boss, 10D, false).damage()).isEqualTo(14D);
    assertThat(boss.equipment(EquipmentSlot.CHEST).isEmpty()).isFalse();
  }

  @Test
  void theSameTargetWaitsItsSpacing() {
    learn(1);
    FakeLiving zombie = armored();
    shred(zombie);
    craft.bench.kit.hit(craft.bench.player, zombie, 10D, false);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240));
    shred(zombie);

    assertThat(craft.bench.kit.hit(craft.bench.player, zombie, 10D, false).damage()).isEqualTo(10D);
    assertThat(zombie.equipment(EquipmentSlot.CHEST).isEmpty()).isFalse();
  }

  @Test
  void anotherTargetIsNotHeldByTheSpacing() {
    learn(1);
    FakeLiving first = armored();
    shred(first);
    craft.bench.kit.hit(craft.bench.player, first, 10D, false);
    FakeLiving second = armored();
    shred(second);

    assertThat(craft.bench.kit.hit(craft.bench.player, second, 10D, false).damage()).isEqualTo(14D);
  }

  private void learn(int level) {
    craft.ability(AbilitySlot.THIRD, level, UnmakingBlow.class);
    cleave = craft.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  private FakeLiving armored() {
    FakeLiving zombie = MutationKit.zombie(craft.bench.world, 0.5D, 61D, 1.5D);
    zombie.setAttributeBase(art.arcane.adapt.api.attribute.Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    zombie.setEquipment(EquipmentSlot.HEAD, FakeItem.tool("iron_helmet", 165));
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240));
    return zombie;
  }

  private void shred(LivingRef target) {
    cleave.applyStacks(craft.bench.player, target, cleave.getMaxStacks(1), 200L);
    assertThat(cleave.stacks(craft.bench.player, target)).isEqualTo(cleave.getMaxStacks(1));
  }

  private int dropped(Id type) {
    int count = 0;
    for (EntityRef entity : craft.bench.world.entities()) {
      if (entity instanceof ItemEntityRef drop && drop.isValid() && type.equals(drop.item().type())) {
        count += drop.item().amount();
      }
    }
    return count;
  }
}
