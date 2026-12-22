package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Ranged leading Enchanting, second ability: Ward Breaker lets full-draw arrows and bolts cut through part of a mob's
 * Protection, and each protective enchantment level it wears adds damage.
 */
class WardBreakerTest {
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillEnchanting.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void wear(FakeLiving target, String enchantment, int level) {
    target.setEquipment(EquipmentSlot.CHEST, new FakeItem(Id.minecraft("iron_chestplate"), 1).enchant(enchantment, level));
  }

  @Test
  void aFullDrawStealsOnlyOneWardAndCapsItsStrengthAndLifetime() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 3);
    Id speed = Id.minecraft("speed");
    Id strength = Id.minecraft("strength");
    zombie.addEffect(EffectInstance.of(speed, 700, 1));
    zombie.addEffect(EffectInstance.of(strength, 700, 3));
    archery.hit(archery.loose(), zombie, 4D);
    assertThat(zombie.hasEffect(speed)).isTrue();
    assertThat(zombie.hasEffect(strength)).isFalse();
    assertThat(bench.player.effect(strength).amplifier()).isEqualTo(1);
    assertThat(bench.player.effect(strength).durationTicks()).isEqualTo(240);
  }

  @Test
  void aFullDrawArrowIgnoresUpToTheLevelsPointsAndGainsDamagePerWardLevel() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 1);
    wear(zombie, "protection", 4);

    double damage = archery.hit(archery.loose(), zombie, 8.4D).damage();

    assertThat(damage).isCloseTo((8.4D / 0.84D) + 1D, within(1.0E-9D));
  }

  @Test
  void noPiercingIsNeeded() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 1);
    wear(zombie, "protection", 4);
    FakeProjectile arrow = archery.loose();

    assertThat(arrow.pierceLevel()).isZero();
    assertThat(archery.hit(arrow, zombie, 8.4D).damage()).isGreaterThan(8.4D);
  }

  @Test
  void aProtectionIVSetLosesAtMostEightPointsAtTopLevel() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 3);
    for (EquipmentSlot slot : ARMOR) {
      zombie.setEquipment(slot, new FakeItem(Id.minecraft("iron_chestplate"), 1).enchant("protection", 4));
    }

    double damage = archery.hit(archery.loose(), zombie, 3.6D).damage();

    assertThat(damage).isCloseTo((3.6D / 0.36D * 0.68D) + 4D, within(1.0E-9D));
  }

  @Test
  void aCrossbowBoltWithoutPiercingAlsoBreaksTheWard() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 1);
    wear(zombie, "protection", 4);
    bench.player.holding(new FakeItem(Id.minecraft("crossbow"), 1));

    double damage = archery.hit(archery.loose(0.5F, new Vec3(0D, 0D, 1D)), zombie, 8.4D).damage();

    assertThat(damage).isCloseTo((8.4D / 0.84D) + 1D, within(1.0E-9D));
  }

  @Test
  void aHalfDrawnArrowChangesNothing() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 3);
    wear(zombie, "protection", 4);

    assertThat(archery.hit(archery.loose(0.5F, new Vec3(0D, 0D, 1D)), zombie, 8.4D).damage()).isEqualTo(8.4D);
  }

  @Test
  void unenchantedArmorChangesNothing() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 3);
    zombie.setEquipment(EquipmentSlot.CHEST, new FakeItem(Id.minecraft("iron_chestplate"), 1));

    assertThat(archery.hit(archery.loose(), zombie, 8.4D).damage()).isEqualTo(8.4D);
  }

  @Test
  void unbreakingOrThornsAloneChangesNothing() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 3);
    zombie.setEquipment(EquipmentSlot.CHEST, new FakeItem(Id.minecraft("iron_chestplate"), 1).enchant("unbreaking", 3)
        .enchant("thorns", 3));

    assertThat(archery.hit(archery.loose(), zombie, 8.4D).damage()).isEqualTo(8.4D);
  }

  @Test
  void blastProtectionAddsDamageButIgnoresNoArrowProtection() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 1);
    wear(zombie, "blast_protection", 4);

    assertThat(archery.hit(archery.loose(), zombie, 8.4D).damage()).isCloseTo(9.4D, within(1.0E-9D));
  }

  @Test
  void theBonusStopsAtEightLevels() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 1);
    for (EquipmentSlot slot : ARMOR) {
      zombie.setEquipment(slot, new FakeItem(Id.minecraft("iron_chestplate"), 1).enchant("fire_protection", 4));
    }

    assertThat(archery.hit(archery.loose(), zombie, 8D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void theSameTargetIsNotBrokenAgainWithinThreeSeconds() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 1);
    wear(zombie, "protection", 4);
    archery.hit(archery.loose(), zombie, 8.4D);
    bench.advance(40);

    assertThat(archery.hit(archery.loose(), zombie, 8.4D).damage()).isEqualTo(8.4D);
    bench.advance(25);
    assertThat(archery.hit(archery.loose(), zombie, 8.4D).damage()).isGreaterThan(8.4D);
  }

  @Test
  void aPlayerInProtectionTakesNoExtraDamage() {
    bench.ability("ranged", "enchanting", AbilitySlot.SECOND, 3);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, SignatureBench.Y, 8.5D)));
    wear(rival, "protection", 4);

    assertThat(archery.hit(archery.loose(), rival, 8.4D).damage()).isEqualTo(8.4D);
  }
}
