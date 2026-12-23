package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Stormshot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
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

/** Blocking leading Ranged, second ability: Ricochet Mirror sends reflected shots back as Stormshot arrows. */
class RicochetMirrorTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "ranged", SkillRanged.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aParriedShotFliesBackWithTheFirstLevelOfStormshot() {
    shield.ability(AbilitySlot.SECOND, 1, RicochetMirror.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    FakeProjectile arrow = shot("arrow", archer);

    parry(arrow);

    assertThat(arrow.shooter()).isSameAs(shield.bench.player);
    assertThat(Stormshot.STORM_LEVEL.getOrDefault(arrow, 0)).isEqualTo(1);
    assertThat(arrow.pierceLevel()).isEqualTo(1);
    assertThat(arrow.velocity().length()).isGreaterThan(1.6D);
  }

  @Test
  void theTopLevelPiercesThreeAndFliesFaster() {
    shield.ability(AbilitySlot.SECOND, 3, RicochetMirror.class);
    FakeProjectile arrow = shot("arrow", shield.zombie(0.5D, 8D));

    parry(arrow);

    assertThat(arrow.pierceLevel()).isEqualTo(3);
    assertThat(Stormshot.STORM_LEVEL.getOrDefault(arrow, 0)).isEqualTo(3);
    assertThat(arrow.velocity().length()).isGreaterThan(2.1D);
  }

  @Test
  void theFirstLevelBouncesTwiceAtFullStormshotDamage() {
    shield.ability(AbilitySlot.SECOND, 1, RicochetMirror.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    FakeLiving first = shield.zombie(2.5D, 8D);
    FakeLiving second = shield.zombie(4.5D, 8D);
    FakeLiving third = shield.zombie(6.5D, 8D);
    FakeProjectile arrow = shot("arrow", archer);
    parry(arrow);

    EntityDamageByEntityEvent hit = landOn(arrow, archer);

    assertThat(first.damageTaken()).isCloseTo(hit.damage(), within(0.001D));
    assertThat(second.damageTaken()).isCloseTo(hit.damage(), within(0.001D));
    assertThat(third.damageTaken()).isZero();
    assertThat(hit.damage()).isGreaterThan(6D);
  }

  @Test
  void theTopLevelBouncesFourTimes() {
    shield.ability(AbilitySlot.SECOND, 3, RicochetMirror.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    FakeLiving[] crowd = {shield.zombie(2.5D, 8D), shield.zombie(4.5D, 8D), shield.zombie(6.5D, 8D), shield.zombie(8.5D, 8D)};
    FakeProjectile arrow = shot("arrow", archer);
    parry(arrow);

    landOn(arrow, archer);

    for (FakeLiving struck : crowd) {
      assertThat(struck.damageTaken()).isPositive();
    }
  }

  @Test
  void everyMobTheShotHitsIsRooted() {
    shield.ability(AbilitySlot.SECOND, 1, RicochetMirror.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    FakeLiving beside = shield.zombie(2.5D, 8D);
    FakeProjectile arrow = shot("arrow", archer);
    parry(arrow);

    landOn(arrow, archer);

    assertThat(archer.attributeValue(Attributes.MOVEMENT_SPEED)).isZero();
    assertThat(beside.attributeValue(Attributes.MOVEMENT_SPEED)).isZero();
  }

  @Test
  void aPlayerShooterIsHitOnceByThePlainReturn() {
    shield.ability(AbilitySlot.SECOND, 3, RicochetMirror.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 8D);
    FakeLiving beside = shield.zombie(2.5D, 8D);
    FakeProjectile arrow = shot("arrow", rival);

    parry(arrow);
    landOn(arrow, rival);

    assertThat(Stormshot.STORM_LEVEL.getOrDefault(arrow, 0)).isZero();
    assertThat(arrow.pierceLevel()).isZero();
    assertThat(beside.damageTaken()).isZero();
    assertThat(rival.attributeValue(Attributes.MOVEMENT_SPEED)).isNotZero();
  }

  @Test
  void aShotBlockedDuringAPaviseDrawComesBackAsStormshotToo() {
    shield.ability(AbilitySlot.SECOND, 2, RicochetMirror.class);
    shield.bench.kit.learn("blocking", "ranged", AbilitySlot.FIRST, 2);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    FakeProjectile arrow = shot("arrow", archer);
    shield.shield();
    FakeItem bow = FakeItem.tool("bow", 384);
    shield.bench.player.inventory().setMainHand(bow);
    shield.bench.player.setActiveItem(bow);
    shield.bench.adapt.post(new PlayerInteractEvent(shield.bench.player,
        InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bow, null, null, null, UseResult.DEFAULT,
        UseResult.DEFAULT));

    shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, arrow, archer, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
    shield.bench.advance(2);

    assertThat(arrow.shooter()).isSameAs(shield.bench.player);
    assertThat(Stormshot.STORM_LEVEL.getOrDefault(arrow, 0)).isEqualTo(2);
    assertThat(arrow.pierceLevel()).isEqualTo(2);
  }

  @Test
  void aReflectedTridentKeepsItsThrower() {
    shield.ability(AbilitySlot.SECOND, 1, RicochetMirror.class);
    FakeLiving drowned = shield.zombie(0.5D, 8D);
    FakeProjectile trident = shot("trident", drowned);

    parry(trident);

    assertThat(trident.velocity().z()).isPositive();
    assertThat(trident.shooter()).isSameAs(drowned);
  }

  @Test
  void aLateBlockSendsNothingBack() {
    shield.ability(AbilitySlot.SECOND, 3, RicochetMirror.class);
    FakeProjectile arrow = shot("arrow", shield.zombie(0.5D, 8D));

    blockedShot(arrow);
    shield.bench.advance(2);

    assertThat(arrow.shooter()).isNotSameAs(shield.bench.player);
    assertThat(Stormshot.STORM_LEVEL.getOrDefault(arrow, 0)).isZero();
  }

  @Test
  void aShotThatCameInOnADropStillReachesItsArcher() {
    shield.ability(AbilitySlot.SECOND, 3, RicochetMirror.class);
    FakeLiving archer = shield.zombie(3.5D, 14D);
    FakeProjectile arrow = shot("arrow", archer);
    arrow.setVelocity(new Vec3(-0.25D, -0.45D, -1D));

    parry(arrow);

    assertThat(archer.boundingBox().contains(positionAtDepth(arrow, 14D))).isTrue();
  }

  @Test
  void aPlayersShotGoesStraightBackTheWayItCame() {
    shield.ability(AbilitySlot.SECOND, 3, RicochetMirror.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 3.5D, SignatureBench.Y, 14D);
    FakeProjectile arrow = shot("arrow", rival);
    arrow.setVelocity(new Vec3(-0.25D, -0.45D, -1D));

    parry(arrow);

    assertThat(arrow.velocity().normalize().dot(new Vec3(0.25D, 0.45D, 1D).normalize())).isCloseTo(1D, within(1.0E-6D));
  }

  /** Where an arrow in vanilla flight crosses {@code z}. */
  private static Vec3 positionAtDepth(FakeProjectile arrow, double z) {
    Vec3 at = arrow.location().position();
    Vec3 velocity = arrow.velocity();
    while (velocity.z() > 0.01D && at.z() + velocity.z() < z) {
      at = at.add(velocity);
      velocity = velocity.multiply(0.99D).subtract(new Vec3(0D, 0.05D, 0D));
    }
    return at.add(velocity.multiply((z - at.z()) / velocity.z()));
  }

  private void parry(FakeProjectile arrow) {
    shield.shield();
    shield.raise();
    blockedShot(arrow);
    shield.bench.advance(2);
  }

  private EntityDamageByEntityEvent landOn(FakeProjectile arrow, LivingRef target) {
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, shield.bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 6D, false, FinalDamage.IDENTITY));
  }

  private FakeProjectile shot(String type, LivingRef shooter) {
    FakeProjectile shot = shield.bench.world.add(new FakeProjectile(Id.minecraft(type),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    shot.setShooter(shooter);
    shot.setVelocity(new Vec3(0, 0, -1));
    return shot;
  }

  private EntityDamageByEntityEvent blockedShot(FakeProjectile shot) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, shot, shot.shooter(), DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
  }
}
