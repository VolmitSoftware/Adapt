package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.pairs.AfterHit;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Taming leading Blocking, first ability: intercepted shots go back aimed and harder, mend natural shots and pin. */
class LivingShieldsTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillBlocking.class, "blocking", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  private void ready(int level) {
    pets.learn(level);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("blocking", MirrorGuard.class, 1);
    pets.wolf(1.5D, 0.5D);
    pets.player.inventory().setOffHand(FakeItem.tool("shield", 300).withDamage(10));
  }

  @Test
  void anInterceptSendsTheShotBackAtTheShooterAsYourProjectile() {
    ready(1);
    PetMob skeleton = pets.enemy("skeleton", 8.5D, 0.5D);

    FakeProjectile arrow = pets.intercept(skeleton);

    assertThat(arrow.shooter()).isSameAs(pets.player);
    Vec3 aim = skeleton.location().position().add(0D, skeleton.height() * 0.6D, 0D).subtract(arrow.location().position()).normalize();
    assertThat(arrow.velocity().normalize().dot(aim)).isGreaterThan(0.999D);
  }

  @Test
  void theReturnedShotHitsAtTheLevelsShareOfItsDamage() {
    ready(1);
    PetMob first = pets.enemy("skeleton", 8.5D, 0.5D);
    FakeProjectile one = pets.intercept(first);
    assertThat(hit(one, first, 5D).damage()).isCloseTo(5D, within(1.0E-9D));

    stop();
    pets = new PetBench(data.resolve("three"), SkillBlocking.class, "blocking", AbilitySlot.FIRST);
    ready(3);
    PetMob second = pets.enemy("skeleton", 8.5D, 0.5D);
    FakeProjectile three = pets.intercept(second);
    assertThat(hit(three, second, 5D).damage()).isCloseTo(7.5D, within(1.0E-9D));
  }

  @Test
  void aFireballSpentOnTheHitComesBackAtTheLevelsShareAndPinsLikeAnArrow() {
    ready(3);
    PetMob blaze = pets.enemy("blaze", 8.5D, 0.5D);
    hit(pets.intercept(blaze), blaze, 5D);
    FakeProjectile charge = pets.intercept("small_fireball", blaze);

    charge.remove();
    pets.bench.advance(1);

    FakeProjectile back = AfterHit.only(pets.bench, "small_fireball");
    assertThat(back.shooter()).isSameAs(pets.player);
    assertThat(back.velocity().x()).isPositive();
    assertThat(hit(back, blaze, 5D).damage()).isCloseTo(7.5D, within(1.0E-9D));
    assertThat(blaze.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aDispensersFireChargeTurnsBackThoughTheHitSpentIt() {
    ready(1);
    FakeProjectile charge = pets.intercept("small_fireball", null);

    charge.remove();
    pets.bench.advance(1);

    assertThat(AfterHit.only(pets.bench, "small_fireball").velocity().x()).isPositive();
  }

  @Test
  void aReturnedArrowKeepsItsCourseThoughTheGameDropsItOffThePlayer() {
    ready(1);
    FakeProjectile arrow = pets.intercept(pets.enemy("skeleton", 8.5D, 0.5D));

    AfterHit.dropOff(arrow);
    pets.bench.advance(1);

    assertThat(arrow.velocity().x()).isGreaterThan(0.5D);
  }

  @Test
  void aNaturalShootersShotMendsTheShieldByLevel() {
    ready(3);

    pets.intercept(pets.enemy("skeleton", 8.5D, 0.5D));

    assertThat(pets.player.inventory().offHand().damage()).isEqualTo(6);
  }

  @Test
  void aSpawnerSkeletonsShotReturnsButMendsNothing() {
    ready(3);
    PetMob skeleton = pets.enemy("skeleton", 8.5D, 0.5D);
    MobOrigin.record(skeleton, CreatureSpawnEvent.Reason.SPAWNER);

    FakeProjectile arrow = pets.intercept(skeleton);

    assertThat(arrow.shooter()).isSameAs(pets.player);
    assertThat(pets.player.inventory().offHand().damage()).isEqualTo(10);
  }

  @Test
  void aDispenserShotTurnsBackButMendsNothing() {
    ready(3);

    FakeProjectile arrow = pets.intercept(null);

    assertThat(arrow.shooter()).isSameAs(pets.player);
    assertThat(arrow.velocity().x()).isGreaterThan(0D);
    assertThat(pets.player.inventory().offHand().damage()).isEqualTo(10);
  }

  @Test
  void twoReturnedHitsWithinFiveSecondsPinTheShooter() {
    ready(1);
    PetMob skeleton = pets.enemy("skeleton", 8.5D, 0.5D);

    hit(pets.intercept(skeleton), skeleton, 5D);
    assertThat(skeleton.hasEffect(SLOWNESS)).isFalse();
    hit(pets.intercept(skeleton), skeleton, 5D);

    assertThat(skeleton.effect(SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(skeleton.effect(SLOWNESS).durationTicks()).isEqualTo(20);
  }

  @Test
  void aReturnedShotIsNotInterceptedAgain() {
    ready(3);
    PetMob skeleton = pets.enemy("skeleton", 8.5D, 0.5D);
    FakeProjectile arrow = pets.intercept(skeleton);
    pets.player.inventory().setOffHand(FakeItem.tool("shield", 300).withDamage(10));
    arrow.setVelocity(new Vec3(0.1D, 0D, 0D));

    pets.bench.adapt.post(cancelled(arrow, skeleton, 5D));

    assertThat(arrow.velocity().x()).isEqualTo(0.1D);
    assertThat(pets.player.inventory().offHand().damage()).isEqualTo(10);
  }

  @Test
  void withoutMirrorGuardNothingReturns() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.wolf(1.5D, 0.5D);
    PetMob skeleton = pets.enemy("skeleton", 8.5D, 0.5D);

    FakeProjectile arrow = pets.intercept(skeleton);

    assertThat(arrow.shooter()).isSameAs(skeleton);
  }

  private EntityDamageByEntityEvent cancelled(FakeProjectile arrow, LivingRef shooter, double damage) {
    EntityDamageByEntityEvent e = new EntityDamageByEntityEvent(pets.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), damage, false, FinalDamage.IDENTITY);
    e.setCancelled(true);
    return e;
  }

  private EntityDamageByEntityEvent hit(FakeProjectile arrow, LivingRef target, double damage) {
    return pets.bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, pets.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), damage, false, FinalDamage.IDENTITY));
  }

  @SuppressWarnings("unused")
  private FakePlayer owner() {
    return pets.player;
  }
}
