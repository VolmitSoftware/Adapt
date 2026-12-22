package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Axes, third ability: Felling Blow turns a falling axe hit after a Skyrunner move into a shred. */
class FellingBlowTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFallingHitAfterADashAddsTheBonusAndStripsArmor() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    double armor = armor(zombie);
    dash();

    EntityDamageByEntityEvent hit = fall(zombie);

    assertThat(hit.damage()).isCloseTo(6.5D, within(1.0E-9D));
    assertThat(armor(zombie)).isCloseTo(armor - 4D, within(1.0E-9D));
  }

  @Test
  void theTopLevelHitsHarderAndStripsMore() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    double armor = armor(zombie);
    dash();

    EntityDamageByEntityEvent hit = fall(zombie);

    assertThat(hit.damage()).isCloseTo(8D, within(1.0E-9D));
    assertThat(armor(zombie)).isCloseTo(armor - 8D, within(1.0E-9D));
  }

  @Test
  void sunderingCleaveGetsItsFullStackCapAtOnce() {
    learn(1);
    SunderingCleave cleave = bench.upgrade("axes", SunderingCleave.class, 1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    dash();

    fall(zombie);

    assertThat(cleave.stacks(bench.player, zombie)).isEqualTo(cleave.getMaxStacks(1));
  }

  @Test
  void aGroundedHitDoesNothing() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    dash();
    bench.player.setOnGround(true);
    bench.player.setFallDistance(0F);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isEqualTo(5D);
  }

  @Test
  void aHitMoreThanTwoSecondsAfterTheMoveDoesNothing() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    dash();
    bench.advance(41);

    assertThat(fall(zombie).damage()).isEqualTo(5D);
  }

  @Test
  void aFallingHitWithoutAMoveDoesNothing() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    bench.player.setOnGround(false);

    assertThat(fall(zombie).damage()).isEqualTo(5D);
  }

  @Test
  void aBlockingPlayersShieldGoesOnCooldownAndWearsTwiceAsFast() {
    learn(1);
    FakePlayer blocker = bench.platform.player("Blocker", 0.5D, SignatureBench.Y, 2.5D);
    FakeItem shield = FakeItem.tool("shield", 336);
    blocker.setEquipment(EquipmentSlot.OFF_HAND, shield);
    blocker.setBlocking(true);
    dash();

    bench.player.setFallDistance(2F);
    bench.kit.hit(bench.player, blocker, 5D, false);

    assertThat(blocker.cooldownTicks(Id.minecraft("shield"))).isGreaterThanOrEqualTo(100);
    assertThat(blocker.equipment(EquipmentSlot.OFF_HAND).damage()).isGreaterThanOrEqualTo(7);
  }

  @Test
  void theCooldownStopsASecondBlow() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    dash();
    fall(zombie);

    assertThat(fall(zombie).damage()).isEqualTo(5D);
  }

  private void dash() {
    bench.player.holding(FakeItem.of("iron_axe"));
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
  }

  private EntityDamageByEntityEvent fall(AgilityMob target) {
    bench.player.setOnGround(false);
    bench.player.setFallDistance(2F);
    return bench.kit.hit(bench.player, target, 5D, false);
  }

  private double armor(AgilityMob mob) {
    return AdaptAttributeService.get().value(mob, Attributes.ARMOR);
  }

  private void learn(int level) {
    bench.ability("agility", "axes", AbilitySlot.THIRD, level);
  }
}
