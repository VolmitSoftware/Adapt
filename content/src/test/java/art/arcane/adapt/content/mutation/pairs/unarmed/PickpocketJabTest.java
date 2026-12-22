package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Stealth, first ability: Pickpocket Jab lifts the item from an unaware mob's hand. */
class PickpocketJabTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillStealth.class));
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("unarmed", "stealth", AbilitySlot.FIRST, level);
    bench.handler("unarmed", "stealth", AbilitySlot.FIRST, PickpocketJab.class);
  }

  private void hold(FakeLiving mob, EquipmentSlot slot, String type, float dropChance) {
    mob.setEquipment(slot, FakeItem.of(type));
    mob.setEquipmentDropChance(slot, dropChance);
  }

  private void jab(FakeLiving mob) {
    bench.player.setSneaking(true);
    bench.kit.hit(bench.player, mob, 1D, false);
    bench.player.setSneaking(false);
  }

  @Test
  void aSneakingJabOnAnUnawareMobTakesItsItemWithNoComboStacks() {
    learn(1);
    hold(zombie, EquipmentSlot.MAIN_HAND, "bow", 0.085F);

    jab(zombie);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
  }

  @Test
  void theItemIsPocketedWhenTheMobWouldDropIt() {
    learn(1);
    hold(zombie, EquipmentSlot.MAIN_HAND, "iron_sword", 1F);

    jab(zombie);

    assertThat(bench.player.inventory().contains(Id.minecraft("iron_sword"), 1)).isTrue();
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void aSpawnedItemThatFailsTheDropRollIsTakenButNotPocketed() {
    learn(3);
    hold(zombie, EquipmentSlot.MAIN_HAND, "iron_sword", 0.0001F);

    jab(zombie);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(bench.count(Id.minecraft("iron_sword"))).isZero();
  }

  @Test
  void anOffHandShieldIsPocketedToo() {
    learn(3);
    hold(zombie, EquipmentSlot.OFF_HAND, "shield", 1F);

    jab(zombie);

    assertThat(bench.player.inventory().contains(Id.minecraft("shield"), 1)).isTrue();
  }

  @Test
  void aMobTargetingYouKeepsItsItem() {
    learn(3);
    GolemMob skeleton = bench.world.add(new GolemMob(Id.minecraft("skeleton"), new Loc(bench.world, 0.5D, SignatureBench.Y, 2.5D)));
    skeleton.setTarget(bench.player);
    hold(skeleton, EquipmentSlot.MAIN_HAND, "bow", 1F);

    jab(skeleton);

    assertThat(skeleton.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("bow"));
  }

  @Test
  void aStandingJabTakesNothing() {
    learn(3);
    hold(zombie, EquipmentSlot.MAIN_HAND, "iron_sword", 1F);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("iron_sword"));
  }

  @Test
  void aFarmedMobIsDisarmedButGivesNothing() {
    learn(3);
    hold(zombie, EquipmentSlot.MAIN_HAND, "iron_sword", 1F);
    bench.adapt.post(new CreatureSpawnEvent(zombie, zombie.location(), CreatureSpawnEvent.Reason.SPAWNER));

    jab(zombie);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).isEmpty()).isTrue();
    assertThat(bench.count(Id.minecraft("iron_sword"))).isZero();
  }

  @Test
  void theLiftRestsForItsCooldown() {
    learn(1);
    hold(zombie, EquipmentSlot.MAIN_HAND, "iron_sword", 1F);
    jab(zombie);
    FakeLiving second = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 2.5D);
    hold(second, EquipmentSlot.MAIN_HAND, "iron_sword", 1F);

    jab(second);

    assertThat(second.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("iron_sword"));
  }

  @Test
  void withoutTheAbilityTheItemStaysInHand() {
    bench.kit.mutate("unarmed", "stealth");
    hold(zombie, EquipmentSlot.MAIN_HAND, "iron_sword", 1F);

    jab(zombie);

    assertThat(zombie.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("iron_sword"));
  }

  @Test
  void anItemThatIsNotKeptCrumblesAtTheMobsHand() {
    learn(3);
    hold(zombie, EquipmentSlot.MAIN_HAND, "iron_sword", 0.0001F);
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      jab(zombie);

      assertThat(spy.named("pickpocket_crumble")).singleElement()
          .satisfies((UnarmedCueSpy.Sent crumble) -> assertThat(crumble.args().id("item", null)).isEqualTo(Id.minecraft("iron_sword")));
      assertThat(spy.sent("pickpocket")).isFalse();
    }
  }

  @Test
  void aKeptItemDoesNotCrumble() {
    learn(1);
    hold(zombie, EquipmentSlot.MAIN_HAND, "iron_sword", 1F);
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      jab(zombie);

      assertThat(spy.sent("pickpocket_crumble")).isFalse();
    }
  }
}
