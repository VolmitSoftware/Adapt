package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingSkulls;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Stealth, third ability: Skull Mask hides you from mobs of the crafted head's kind. */
class SkullMaskTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillStealth.class, "stealth");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aCraftedZombieHeadHidesYouFromADistantZombie() {
    craft.ability(AbilitySlot.THIRD, 1, SkullMask.class);
    learnParents();
    wearCraftedHead("zombie_head");

    assertThat(target("husk", 12D, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isTrue();
    assertThat(target("frostbite", 12D, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isTrue();
  }

  @Test
  void aZombieCloseByStillNoticesYouAtTheFirstLevel() {
    craft.ability(AbilitySlot.THIRD, 1, SkullMask.class);
    learnParents();
    wearCraftedHead("zombie_head");

    assertThat(target("zombie", 6D, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isFalse();
  }

  @Test
  void theTopLevelLetsYouWalkCloser() {
    craft.ability(AbilitySlot.THIRD, 3, SkullMask.class);
    learnParents();
    wearCraftedHead("zombie_head");

    assertThat(target("zombie", 6D, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isTrue();
  }

  @Test
  void otherKindsAndStruckMobsStillSeeYou() {
    craft.ability(AbilitySlot.THIRD, 3, SkullMask.class);
    learnParents();
    wearCraftedHead("zombie_head");

    assertThat(target("skeleton", 12D, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isFalse();
    assertThat(target("zombie", 12D, EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY).isCancelled()).isFalse();
  }

  @Test
  void aHeadYouDidNotCraftIsNoMask() {
    craft.ability(AbilitySlot.THIRD, 3, SkullMask.class);
    learnParents();
    craft.bench.player.inventory().setArmor(EquipmentSlot.HEAD, FakeItem.of("zombie_head"));

    assertThat(target("zombie", 12D, EntityTargetEvent.Reason.CLOSEST_PLAYER).isCancelled()).isFalse();
  }

  private void learnParents() {
    craft.learn("crafting", "crafting/skulls", 1, CraftingSkulls.class);
    craft.learn("stealth", "stealth/silent_step", 1, StealthCore.class);
  }

  private void wearCraftedHead(String head) {
    ItemRef mask = craft.prepare(FakeItem.of(head), Id.minecraft(head)).result();
    craft.bench.player.inventory().setArmor(EquipmentSlot.HEAD, mask);
  }

  private EntityTargetEvent target(String type, double z, EntityTargetEvent.Reason reason) {
    FakeLiving mob = craft.bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(craft.bench.world, 0.5D, 61D, z)));
    return craft.bench.adapt.post(new EntityTargetEvent(mob, craft.bench.player, reason));
  }
}
