package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Ranged, second ability: Ricochet Mirror sends parried shots back to pin and bounce. */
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
  void aParriedShotFliesBackAndBouncesOnce() {
    shield.ability(AbilitySlot.SECOND, 1, RicochetMirror.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    FakeLiving beside = shield.zombie(2.5D, 8D);
    FakeLiving third = shield.zombie(4.5D, 8D);
    FakeProjectile arrow = shot("arrow", archer);
    shield.shield();
    shield.raise();

    blockedShot(arrow);
    shield.bench.advance(2);
    assertThat(arrow.shooter()).isSameAs(shield.bench.player);
    landOn(arrow, archer);

    assertThat(archer.attributeValue(Attributes.MOVEMENT_SPEED)).isZero();
    assertThat(beside.damageTaken()).isCloseTo(3D, within(0.001D));
    assertThat(third.damageTaken()).isZero();
  }

  @Test
  void theTopLevelBouncesThreeTimes() {
    shield.ability(AbilitySlot.SECOND, 3, RicochetMirror.class);
    FakeLiving archer = shield.zombie(0.5D, 8D);
    FakeLiving[] crowd = {shield.zombie(2.5D, 8D), shield.zombie(4.5D, 8D), shield.zombie(6.5D, 8D)};
    FakeProjectile arrow = shot("arrow", archer);
    shield.shield();
    shield.raise();
    blockedShot(arrow);
    shield.bench.advance(2);

    landOn(arrow, archer);

    for (FakeLiving struck : crowd) {
      assertThat(struck.damageTaken()).isPositive();
    }
  }

  @Test
  void aReflectedTridentKeepsItsThrower() {
    shield.ability(AbilitySlot.SECOND, 1, RicochetMirror.class);
    FakeLiving drowned = shield.zombie(0.5D, 8D);
    FakeProjectile trident = shot("trident", drowned);
    shield.shield();
    shield.raise();

    blockedShot(trident);
    shield.bench.advance(2);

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
  }

  private void landOn(FakeProjectile arrow, FakeLiving target) {
    shield.bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, shield.bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 6D, false, FinalDamage.IDENTITY));
  }

  private FakeProjectile shot(String type, FakeLiving shooter) {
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
