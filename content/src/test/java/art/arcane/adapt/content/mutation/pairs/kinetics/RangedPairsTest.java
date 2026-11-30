package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Stormshot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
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

/** Kinetics leading Ranged: Quiver Quake, Driven Shafts and Braced Draw. */
class RangedPairsTest {
  private static final int Y = SignatureBench.Y;
  private static final Id ARROW = Id.minecraft("arrow");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "ranged", SkillRanged.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void quiverQuakeThrowsStuckArrowsAtTheNearestMob() {
    k.learn(AbilitySlot.FIRST, 1, QuiverQuake.class);
    k.holdMace();
    FakeProjectile stuck = stuckArrow(2D, 0.5D);

    k.smash(k.zombie(0.5D, 5D), 4F);

    assertThat(stuck.isValid()).isFalse();
    assertThat(k.bench.world.entities()).anyMatch((EntityRef entity) -> entity instanceof FakeProjectile arrow
        && arrow.shooter() == k.bench.player && arrow.velocity().z() > 0D);
  }

  @Test
  void quiverQuakeLeavesArrowsOutOfReach() {
    k.learn(AbilitySlot.FIRST, 1, QuiverQuake.class);
    k.holdMace();
    FakeProjectile stuck = stuckArrow(7D, 0.5D);

    k.smash(k.zombie(0.5D, 5D), 4F);

    assertThat(stuck.isValid()).isTrue();
  }

  @Test
  void drivenShaftsAddsDamageForEachStuckArrowOnAPin() {
    k.learn(AbilitySlot.SECOND, 1, DrivenShafts.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    FakeLiving zombie = k.zombie(0.5D, 4.5D);
    double plain = k.bench.kit.hit(k.bench.player, zombie, 4D, false).damage();
    arrowHit(zombie);
    arrowHit(zombie);

    EntityDamageByEntityEvent pin = k.bench.kit.hit(k.bench.player, zombie, 4D, false);

    assertThat(pin.damage()).isGreaterThanOrEqualTo(plain + 2D - 1.0E-9D);
  }

  @Test
  void bracedDrawGivesBackHeavyDrawsSpeedWhileBraced() {
    k.learn(AbilitySlot.THIRD, 3, BracedDraw.class);
    k.bench.upgrade("ranged", Stormshot.class, 1);
    double free = launch().length();
    k.brace();

    double braced = launch().length();

    assertThat(braced).isGreaterThan(free);
  }

  private FakeProjectile stuckArrow(double x, double z) {
    FakeProjectile arrow = new FakeProjectile(ARROW, new Loc(k.bench.world, x, Y, z));
    arrow.setInBlock(true);
    return k.bench.world.add(arrow);
  }

  private void arrowHit(FakeLiving target) {
    FakeProjectile arrow = new FakeProjectile(ARROW, target.location());
    arrow.setShooter(k.bench.player);
    k.bench.adapt.post(new ProjectileHitEvent(k.bench.world.add(arrow), target, null, null));
  }

  private Vec3 launch() {
    FakeProjectile arrow = new FakeProjectile(ARROW, k.bench.player.eyeLocation());
    arrow.setShooter(k.bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 1D));
    k.bench.adapt.post(new ProjectileLaunchEvent(k.bench.world.add(arrow)));
    return arrow.velocity();
  }
}
