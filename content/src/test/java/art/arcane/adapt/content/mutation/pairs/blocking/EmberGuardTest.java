package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.mutation.pairs.AfterHit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Nether, first ability: Ember Guard returns fire shots as soul fire and brands blocked attackers. */
class EmberGuardTest {
  private static final DataKey<Double> FACTOR = DataKey.adapt("ember-guard-damage-factor", DataCodecs.DOUBLE);

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void everyBlockedFireShotFliesBackAtTheFirstLevelWithNoRoll() {
    shield.ability(AbilitySlot.FIRST, 1, EmberGuard.class);
    for (int i = 0; i < 6; i++) {
      FakeLiving blaze = shield.zombie(0.5D, 6D);
      FakeProjectile shot = shot("small_fireball", blaze);

      EntityDamageByEntityEvent hit = shotAt(shot, blaze);
      shield.bench.advance(2);

      assertThat(hit.isCancelled()).isTrue();
      FakeProjectile back = AfterHit.only(shield.bench, "small_fireball");
      assertThat(back.shooter()).isSameAs(shield.bench.player);
      assertThat(BlockingMirror.reflected(back)).isTrue();
      back.remove();
    }
  }

  @Test
  void aGhastFireballAndAWitherSkullReturnToo() {
    shield.ability(AbilitySlot.FIRST, 1, EmberGuard.class);
    FakeLiving ghast = shield.zombie(0.5D, 6D);

    FakeProjectile fireball = shot("fireball", ghast);
    assertThat(shotAt(fireball, ghast).isCancelled()).isTrue();
    assertThat(AfterHit.burst(shield.bench, fireball).isCancelled()).isTrue();
    shield.bench.advance(2);
    FakeProjectile skull = shot("wither_skull", ghast);
    assertThat(shotAt(skull, ghast).isCancelled()).isTrue();
    assertThat(AfterHit.burst(shield.bench, skull).isCancelled()).isTrue();
    shield.bench.advance(2);

    assertThat(AfterHit.only(shield.bench, "fireball").shooter()).isSameAs(shield.bench.player);
    assertThat(AfterHit.only(shield.bench, "wither_skull").shooter()).isSameAs(shield.bench.player);
  }

  @Test
  void theReturnedShotCarriesFullDamageAtTheFirstLevel() {
    shield.ability(AbilitySlot.FIRST, 1, EmberGuard.class);
    FakeLiving blaze = shield.zombie(0.5D, 6D);
    FakeProjectile first = shot("small_fireball", blaze);
    shotAt(first, blaze);
    shield.bench.advance(2);
    assertThat(AfterHit.only(shield.bench, "small_fireball").data().getOrDefault(FACTOR, 0D)).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void theReturnedShotCarriesOneAndAHalfTimesDamageAtTheTopLevel() {
    shield.ability(AbilitySlot.FIRST, 3, EmberGuard.class);
    FakeLiving blaze = shield.zombie(0.5D, 6D);
    FakeProjectile top = shot("small_fireball", blaze);
    shotAt(top, blaze);
    shield.bench.advance(2);
    assertThat(AfterHit.only(shield.bench, "small_fireball").data().getOrDefault(FACTOR, 0D)).isCloseTo(1.5D, within(1.0E-6D));
  }

  @Test
  void aDragonFireballAndAnArrowAreLeftAlone() {
    shield.ability(AbilitySlot.FIRST, 3, EmberGuard.class);
    FakeLiving dragon = shield.zombie(0.5D, 6D);
    FakeProjectile breath = shot("dragon_fireball", dragon);
    assertThat(shotAt(breath, dragon).isCancelled()).isFalse();
    FakeProjectile arrow = shot("arrow", dragon);
    assertThat(shotAt(arrow, dragon).isCancelled()).isFalse();
    assertThat(BlockingMirror.reflected(breath)).isFalse();
  }

  @Test
  void aBlazeChargeTheHitUsedUpStillHurtsTheBlaze() {
    shield.ability(AbilitySlot.FIRST, 3, EmberGuard.class);
    FakeLiving blaze = shield.zombie(0.5D, 6D);
    blaze.setFireImmune(true);
    FakeProjectile charge = shot("small_fireball", blaze);
    shotAt(charge, blaze);
    charge.remove();
    shield.bench.advance(2);
    FakeProjectile shot = AfterHit.only(shield.bench, "small_fireball");
    assertThat(shot.velocity().z()).isPositive();

    shield.bench.adapt.post(new ProjectileHitEvent(shot, blaze, null, null));
    shield.bench.advance(2);

    assertThat(20D - blaze.health()).isCloseTo(7.5D, within(1.0E-6D));
    EntityDamageByEntityEvent vanilla = shield.bench.adapt.post(new EntityDamageByEntityEvent(blaze, shot, shield.bench.player,
        DamageCause.PROJECTILE, Id.minecraft("fireball"), 5D, false, FinalDamage.IDENTITY));
    assertThat(vanilla.isCancelled()).isTrue();
  }

  @Test
  void aBlockedMeleeHitBrandsTheAttackerWithoutAnyBurning() {
    shield.ability(AbilitySlot.FIRST, 1, EmberGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 4D);
    shield.bench.advance(20);

    assertThat(attacker.fireTicks()).isEqualTo(60);
    assertThat(20D - attacker.health()).isCloseTo(1D, within(1.0E-6D));
    shield.bench.advance(40);
    assertThat(20D - attacker.health()).isCloseTo(3D, within(1.0E-6D));
  }

  @Test
  void theTopLevelBurnsLongerAndHarder() {
    shield.ability(AbilitySlot.FIRST, 3, EmberGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 4D);
    shield.bench.advance(20);

    assertThat(attacker.fireTicks()).isEqualTo(100);
    assertThat(20D - attacker.health()).isCloseTo(2D, within(1.0E-6D));
  }

  @Test
  void aFireImmuneAttackerSmoulderingTakesSoulBurnButNoFire() {
    shield.ability(AbilitySlot.FIRST, 1, EmberGuard.class);
    FakeLiving skeleton = shield.zombie(0.5D, 2.5D);
    skeleton.setFireImmune(true);

    shield.blocked(skeleton, 4D);
    shield.bench.advance(20);

    assertThat(skeleton.fireTicks()).isZero();
    assertThat(20D - skeleton.health()).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void aPlayerAttackerTakesHalfTheSoulBurn() {
    shield.ability(AbilitySlot.FIRST, 1, EmberGuard.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    shield.blocked(rival, 4D);
    shield.bench.advance(20);

    assertThat(rival.maxHealth() - rival.health()).isCloseTo(0.5D, within(1.0E-6D));
  }

  @Test
  void aHitTheShieldDoesNotBlockLeavesNoBrand() {
    shield.ability(AbilitySlot.FIRST, 1, EmberGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.struck(attacker, 4D);
    shield.bench.advance(20);

    assertThat(attacker.fireTicks()).isZero();
    assertThat(attacker.health()).isCloseTo(20D, within(1.0E-6D));
  }

  private FakeProjectile shot(String type, FakeLiving shooter) {
    FakeProjectile shot = new FakeProjectile(Id.minecraft(type), new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D));
    shot.setShooter(shooter);
    shot.setVelocity(new Vec3(0, 0, -1));
    return shield.bench.world.add(shot);
  }

  private EntityDamageByEntityEvent shotAt(FakeProjectile shot, FakeLiving shooter) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, shot, shooter, DamageCause.PROJECTILE,
        Id.minecraft("fireball"), 5D, false, FinalDamage.IDENTITY, base -> base));
  }
}
