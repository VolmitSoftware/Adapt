package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Stealth, third ability: Skull Mask hides you from mobs of the crafted head's family. */
class SkullMaskTest {
  @TempDir
  Path data;

  private CraftingBench craft;
  private SkullMask mask;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillStealth.class, "stealth");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aHelmetAndAHeadCraftIntoAMaskThatKeepsTheHelmet() {
    learn(1);
    ItemRef helmet = FakeItem.tool("iron_helmet", 165);
    helmet.setDamage(12);

    ItemRef crafted = craft.prepare(FakeItem.tool("iron_helmet", 165), SkullMask.RECIPE, helmet, FakeItem.of("zombie_head")).result();

    assertThat(crafted.type()).isEqualTo(Id.minecraft("iron_helmet"));
    assertThat(crafted.damage()).isEqualTo(12);
    assertThat(crafted.data().get(SkullMask.HEAD)).isEqualTo("zombie_head");
    assertThat(crafted.data().get(SkullMask.MASKED_BY)).isEqualTo(craft.bench.player.uuid());
    assertThat(ItemVariants.SKULL_MASK.fits(crafted.type())).isTrue();
  }

  @Test
  void aPlayerWithoutTheAbilityGetsNoMask() {
    craft.mutateOnly();

    ItemRef crafted = craft.prepare(FakeItem.tool("iron_helmet", 165), SkullMask.RECIPE, FakeItem.tool("iron_helmet", 165),
        FakeItem.of("zombie_head")).result();

    assertThat(crafted == null || crafted.isEmpty() || crafted.data().get(SkullMask.HEAD) == null).isTrue();
  }

  @Test
  void aGridWithTwoHeadsOrANonHelmetGivesNothing() {
    learn(1);

    assertThat(craft.prepare(FakeItem.tool("iron_helmet", 165), SkullMask.RECIPE, FakeItem.tool("iron_helmet", 165),
        FakeItem.of("zombie_head"), FakeItem.of("skeleton_skull")).result().isEmpty()).isTrue();
    assertThat(craft.prepare(FakeItem.tool("iron_chestplate", 240), SkullMask.RECIPE, FakeItem.tool("iron_chestplate", 240),
        FakeItem.of("zombie_head")).result().isEmpty()).isTrue();
  }

  @Test
  void theZombieFamilyIgnoresAWearerOfAZombieHeadFromBeyondTheFirstLevelsRange() {
    learn(1);
    wear("zombie_head");

    for (String kind : new String[] {"zombie", "husk", "drowned", "zombie_villager"}) {
      assertThat(target(kind, 12D, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).as(kind).isTrue();
    }
  }

  @Test
  void eachHeadFoolsItsOwnFamily() {
    learn(1);
    wear("wither_skeleton_skull");
    assertThat(target("wither_skeleton", 12D, EntityTrait.MONSTER).isCancelled()).isTrue();
    wear("piglin_head");
    assertThat(target("piglin_brute", 12D, EntityTrait.MONSTER).isCancelled()).isTrue();
    wear("dragon_head");
    assertThat(target("enderman", 12D, EntityTrait.MONSTER).isCancelled()).isTrue();
    wear("creeper_head");
    assertThat(target("creeper", 12D, EntityTrait.MONSTER).isCancelled()).isTrue();
    wear("skeleton_skull");
    assertThat(target("bogged", 12D, EntityTrait.MONSTER).isCancelled()).isTrue();
  }

  @Test
  void aMobWithinTheNoticeRangeStillSeesYouAndTheRangeShrinksWithLevel() {
    learn(1);
    wear("zombie_head");
    assertThat(target("zombie", 5D, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).as("level 1 at 5").isFalse();
    craft.close();
    start();

    learn(2);
    wear("zombie_head");
    assertThat(target("zombie", 5D, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).as("level 2 at 5").isTrue();
    assertThat(target("zombie", 2D, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).as("level 2 at 2").isFalse();
    craft.close();
    start();

    learn(3);
    wear("zombie_head");
    assertThat(target("zombie", 1D, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).as("level 3 at 1").isTrue();
  }

  @Test
  void strikingAMobEndsTheMaskForThatMobOnly() {
    learn(3);
    wear("zombie_head");
    FakeMob struck = zombie("zombie", 12D);
    FakeMob other = zombie("zombie", 14D);

    craft.bench.adapt.post(new EntityDamageByEntityEvent(struck, craft.bench.player, craft.bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));

    assertThat(post(struck, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isFalse();
    assertThat(post(other, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isTrue();
    assertThat(post(other, EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY).isCancelled()).isFalse();
  }

  @Test
  void otherFamiliesAreNotFooledBelowTheTopLevel() {
    learn(2);
    wear("zombie_head");

    assertThat(target("skeleton", 40D, EntityTrait.MONSTER).isCancelled()).isFalse();
  }

  @Test
  void theTopLevelHalvesTheNoticeRangeOfOtherHostiles() {
    learn(3);
    wear("zombie_head");

    assertThat(target("skeleton", 20D, EntityTrait.MONSTER).isCancelled()).as("beyond half of 32").isTrue();
    assertThat(target("skeleton", 10D, EntityTrait.MONSTER).isCancelled()).as("inside half of 32").isFalse();
  }

  @Test
  void aHelmetOfAnotherPlayerIsNoMask() {
    learn(3);
    wear("zombie_head");
    craft.bench.player.inventory().armor(EquipmentSlot.HEAD).data().set(SkullMask.MASKED_BY, UUID.randomUUID());

    assertThat(target("zombie", 12D, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isFalse();
  }

  @Test
  void theStatLinesNameTheRangeAndTheHalving() {
    learn(1);
    StatLines first = new StatLines();
    StatLines third = new StatLines();

    mask.addSignatureStats(1, first);
    mask.addSignatureStats(3, third);

    assertThat(first.lines().get(0)).contains("6");
    assertThat(third.lines().get(0)).contains("0");
    assertThat(first.lines().get(1)).isNotEqualTo(third.lines().get(1));
  }

  private void learn(int level) {
    mask = craft.ability(AbilitySlot.THIRD, level, SkullMask.class);
    craft.learn("stealth", "stealth/silent_step", 1, StealthCore.class);
  }

  private void wear(String head) {
    ItemRef crafted = craft.prepare(FakeItem.tool("iron_helmet", 165), SkullMask.RECIPE, FakeItem.tool("iron_helmet", 165),
        FakeItem.of(head)).result();
    craft.bench.player.inventory().setArmor(EquipmentSlot.HEAD, crafted);
  }

  private FakeMob zombie(String type, double z) {
    FakeMob mob = FakeMob.at(craft.bench.world, Id.minecraft(type), 0.5D, 61D, z);
    mob.trait(EntityTrait.MONSTER);
    mob.setAttributeBase(Attributes.FOLLOW_RANGE, 32D);
    return mob;
  }

  private EntityTargetEvent post(FakeMob mob, EntityTargetEvent.Reason reason) {
    return craft.bench.adapt.post(new EntityTargetEvent(mob, craft.bench.player, reason));
  }

  private EntityTargetEvent target(String type, double z, EntityTargetEvent.Reason reason) {
    return post(zombie(type, z), reason);
  }

  private EntityTargetEvent target(String type, double z, EntityTrait trait) {
    FakeMob mob = zombie(type, z);
    mob.trait(trait);
    return post(mob, EntityTargetEvent.Reason.CLOSEST_PLAYER);
  }
}
