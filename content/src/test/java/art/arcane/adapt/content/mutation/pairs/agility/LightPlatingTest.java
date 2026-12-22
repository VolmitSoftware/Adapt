package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPreferences;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillUnarmed;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Unarmed, third ability: Light Plating lightens worn armor for Glass Cannon. */
class LightPlatingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void platedHitsInArmorStrikeHarder() {
    learn(1);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    double plain = bench.kit.hit(bench.player, zombie, 3D, false).damage();
    plating();

    assertThat(bench.kit.hit(bench.player, zombie, 3D, false).damage()).isGreaterThan(plain);
  }

  @Test
  void withoutPlatingTheHitIsPlain() {
    learn(3);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    double plain = bench.kit.hit(bench.player, zombie, 3D, false).damage();

    assertThat(bench.kit.hit(bench.player, zombie, 3D, false).damage()).isEqualTo(plain);
  }

  @Test
  void aFullPlateRefundReachesButDoesNotBeatTheUnarmoredPunch() {
    learn(3);
    AgilityMob target = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    double bare = hit(target);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    assertThat(hit(target)).isLessThan(bare);
    plating();
    assertThat(hit(target)).isCloseTo(bare, within(1.0E-6D));
  }

  @Test
  void theThreeRanksRecoverIncreasingSharesOfTheLostPunch() {
    learn(1);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    AgilityMob target = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    plating();
    double first = hit(target);
    bench.kit.learn("agility", "unarmed", AbilitySlot.THIRD, 2);
    double second = hit(target);
    bench.kit.learn("agility", "unarmed", AbilitySlot.THIRD, 3);
    assertThat(second).isGreaterThan(first);
    assertThat(hit(target)).isGreaterThan(second);
  }

  @Test
  void noArmorGivesNothingToRefund() {
    learn(3);
    AgilityMob target = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    double plain = hit(target);
    plating();
    assertThat(hit(target)).isCloseTo(plain, within(1.0E-6D));
  }

  @Test
  void disablingTitanFistsCombatAlsoDisablesTheRefund() {
    learn(3);
    assertThat(PlayerPreferences.set(bench.registry.getAdaptation(TitanFists.ID), bench.profile,
        UnarmedPreferences.COMBAT, CommonPreferences.Toggle.OFF)).isTrue();
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    AgilityMob target = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    double plain = hit(target);
    plating();
    assertThat(hit(target)).isEqualTo(plain);
  }

  @Test
  void aSwordInEitherHandCannotUseTheRefund() {
    learn(3);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    AgilityMob target = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    bench.player.inventory().setOffHand(FakeItem.tool("iron_sword", 240));
    double plain = hit(target);
    plating();
    assertThat(hit(target)).isEqualTo(plain);
    bench.player.inventory().setOffHand(FakeItem.of("air"));
    bench.player.holding(FakeItem.tool("iron_sword", 240));
    assertThat(hit(target)).isEqualTo(plain);
  }

  @Test
  void invalidSharesCannotInventDamageOrPoisonTheHit() {
    learn(3);
    AgilityMob target = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    double bare = hit(target);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    double plain = hit(target);
    plating();
    LightPlating ability = bench.handler("agility", "unarmed", AbilitySlot.THIRD, LightPlating.class);
    ability.getConfig().ignoredByLevel[2] = 2D;
    assertThat(hit(target)).isCloseTo(bare, within(1.0E-6D));
    ability.getConfig().ignoredByLevel[2] = Double.NaN;
    assertThat(hit(target)).isEqualTo(plain);
  }

  @Test
  void armorAlreadyExemptFromTitanFistsCannotBeRefundedTwice() {
    learn(3);
    AgilityMob target = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    double bare = hit(target);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    Subscription exemption = TitanFists.exemptArmor((player, slot) -> player == bench.player && slot == EquipmentSlot.CHEST);
    try {
      assertThat(hit(target)).isCloseTo(bare, within(1.0E-6D));
      plating();
      assertThat(hit(target)).isCloseTo(bare, within(1.0E-6D));
    } finally {
      exemption.cancel();
    }
  }

  @Test
  void aZeroDamageAttackDoesNotGainARefund() {
    learn(3);
    AgilityMob target = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    double plain = bench.kit.hit(bench.player, target, 0D, false).damage();
    plating();
    assertThat(bench.kit.hit(bench.player, target, 0D, false).damage()).isEqualTo(plain);
  }

  private double hit(AgilityMob target) {
    return bench.kit.hit(bench.player, target, 3D, false).damage();
  }

  private void plating() {
    AdaptAttributeService.get().apply(bench.player, AgilityArmorUp.ID.toString(), "plating", Attributes.ARMOR, 4D,
        AttributeOperation.ADD_VALUE);
  }

  private void learn(int level) {
    bench.ability("agility", "unarmed", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "unarmed", TitanFists.class, 1);
  }
}
