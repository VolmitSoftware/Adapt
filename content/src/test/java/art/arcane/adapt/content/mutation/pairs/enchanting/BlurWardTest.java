package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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

/** Enchanting leading Agility, third ability: Blur Ward turns armor Protection into melee dodges while moving. */
class BlurWardTest {
  private static final double HIT = 4D;
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theChanceScalesWithSummedProtectionLevels() {
    BlurWard ward = learn(1);
    wearProtection(4);

    assertThat(BlurWard.protectionLevels(bench.player)).isEqualTo(16);
    assertThat(ward.chance(4, 1, false)).isCloseTo(0.08D, within(1.0E-9D));
    assertThat(ward.chance(8, 1, false)).isCloseTo(0.16D, within(1.0E-9D));
    assertThat(ward.chance(16, 2, false)).isCloseTo(0.40D, within(1.0E-9D));
    assertThat(ward.chance(16, 3, false)).isCloseTo(0.48D, within(1.0E-9D));

    bench.player.setEquipment(EquipmentSlot.CHEST, FakeItem.of("diamond_chestplate").enchant("fire_protection", 3)
        .enchant("blast_protection", 2));

    assertThat(BlurWard.protectionLevels(bench.player)).isEqualTo(17);
  }

  @Test
  void mobAndPlayerCapsHoldAtEachLevel() {
    BlurWard ward = learn(1);

    assertThat(ward.chance(40, 1, false)).isCloseTo(0.30D, within(1.0E-9D));
    assertThat(ward.chance(40, 2, false)).isCloseTo(0.40D, within(1.0E-9D));
    assertThat(ward.chance(40, 3, false)).isCloseTo(0.50D, within(1.0E-9D));
    assertThat(ward.chance(16, 3, true)).isCloseTo(0.24D, within(1.0E-9D));
    assertThat(ward.chance(40, 1, true)).isCloseTo(0.15D, within(1.0E-9D));
    assertThat(ward.chance(40, 2, true)).isCloseTo(0.20D, within(1.0E-9D));
    assertThat(ward.chance(40, 3, true)).isCloseTo(0.25D, within(1.0E-9D));
  }

  @Test
  void aSprintingPlayerDodgesAMeleeHitAtTheFirstLevel() {
    certain(learn(1));
    wearProtection(1);
    bench.player.setSprinting(true);

    EntityDamageByEntityEvent hit = melee(zombie());

    assertThat(hit.isCancelled()).isTrue();
  }

  @Test
  void standingOrSneakingNeverDodges() {
    certain(learn(3));
    wearProtection(4);
    bench.player.setOnGround(true);

    assertThat(melee(zombie()).isCancelled()).isFalse();

    bench.player.setSprinting(true);
    bench.player.setSneaking(true);

    assertThat(melee(zombie()).isCancelled()).isFalse();
  }

  @Test
  void noArmorProtectionMeansNoDodge() {
    certain(learn(3));
    bench.player.setSprinting(true);

    assertThat(melee(zombie()).isCancelled()).isFalse();
  }

  @Test
  void aPlayerHitWithinASecondOfADodgedOneAlwaysLands() throws InterruptedException {
    BlurWard ward = learn(1);
    certain(ward);
    wearProtection(4);
    bench.player.setSprinting(true);
    FakePlayer rival = bench.platform.player("Rival", 1.5D, SignatureBench.Y, 0.5D);

    assertThat(melee(rival).isCancelled()).isTrue();
    assertThat(melee(rival).isCancelled()).isFalse();
    assertThat(melee(zombie()).isCancelled()).isTrue();

    Thread.sleep(1_050L);

    assertThat(melee(rival).isCancelled()).isTrue();
  }

  @Test
  void theTopLevelDodgeRefundsOneSkyrunnerChargeGatedThreeSeconds() {
    certain(learn(3));
    Skyrunner skyrunner = AgilityRig.learn(bench, Skyrunner.class, 2);
    wearProtection(1);
    AgilityRig.airborne(bench, 6);
    skyrunner.setCharges(bench.player, 0, 2);

    assertThat(melee(zombie()).isCancelled()).isTrue();
    assertThat(skyrunner.charges.get(bench.player.uuid())).isEqualTo(1);

    assertThat(melee(zombie()).isCancelled()).isTrue();
    assertThat(skyrunner.charges.get(bench.player.uuid())).isEqualTo(1);
  }

  @Test
  void aLowerLevelDodgeRefundsNothing() {
    certain(learn(2));
    Skyrunner skyrunner = AgilityRig.learn(bench, Skyrunner.class, 2);
    wearProtection(1);
    AgilityRig.airborne(bench, 6);
    skyrunner.setCharges(bench.player, 0, 2);

    assertThat(melee(zombie()).isCancelled()).isTrue();
    assertThat(skyrunner.charges.get(bench.player.uuid())).isZero();
  }

  @Test
  void projectilesAndExplosionsAreUntouched() {
    certain(learn(3));
    wearProtection(4);
    bench.player.setSprinting(true);
    TestMob skeleton = TestMob.spawn(bench.platform, "skeleton", 1.5D, 0.5D);
    TestMob creeper = TestMob.spawn(bench.platform, "creeper", 1.5D, 0.5D);

    assertThat(hit(skeleton, DamageCause.PROJECTILE).isCancelled()).isFalse();
    assertThat(hit(creeper, DamageCause.ENTITY_EXPLOSION).isCancelled()).isFalse();
  }

  private BlurWard learn(int level) {
    bench.ability("enchanting", "agility", AbilitySlot.THIRD, level);
    return bench.handler("enchanting", "agility", AbilitySlot.THIRD, BlurWard.class);
  }

  /** Raises the per level chance and both caps to one, so a protected moving player always dodges. */
  private static void certain(BlurWard ward) {
    ward.getConfig().chancePerLevelByLevel = new double[]{1D, 1D, 1D};
    ward.getConfig().capByLevel = new double[]{1D, 1D, 1D};
    ward.getConfig().playerFactor = 1D;
    ward.getConfig().playerCapByLevel = new double[]{1D, 1D, 1D};
  }

  private void wearProtection(int level) {
    for (EquipmentSlot slot : ARMOR) {
      bench.player.setEquipment(slot, FakeItem.of("iron_chestplate").enchant("protection", level));
    }
  }

  private EntityDamageByEntityEvent melee(EntityRef attacker) {
    return hit(attacker, DamageCause.ENTITY_ATTACK);
  }

  private EntityDamageByEntityEvent hit(EntityRef attacker, DamageCause cause) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, cause,
        Id.minecraft("mob_attack"), HIT, false, FinalDamage.IDENTITY));
  }

  private TestMob zombie() {
    return TestMob.spawn(bench.platform, "zombie", 1.5D, 0.5D);
  }
}
