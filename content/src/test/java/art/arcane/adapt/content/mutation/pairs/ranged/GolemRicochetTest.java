package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.StandInBolts;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Golemancy, second ability: Golem Ricochet bounces arrows off your golems at their foe. */
class GolemRicochetTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;
  private GolemFixture golems;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillGolemancy.class));
    archery = new Archery(bench);
    golems = new GolemFixture(bench);
    zombie = MutationKit.zombie(bench.world, 8.5D, SignatureBench.Y, 6.5D);
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
  }

  @Test
  void anArrowOffYourGolemFliesAtItsFoeAndHitsHarder() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    RangedMob golem = golems.golem(0.5D, 6.5D);
    golem.setTarget(zombie);
    FakeProjectile arrow = archery.loose();

    ProjectileHitEvent hit = bench.adapt.post(new ProjectileHitEvent(arrow, golem, null, null));

    assertThat(hit.isCancelled()).isTrue();
    FakeProjectile bounced = flying(arrow);
    assertThat(bounced.velocity().x()).isGreaterThan(0D);
    assertThat(archery.hit(bounced, zombie, 10D).damage()).isCloseTo(11D, within(1.0E-9D));
  }

  @Test
  void theBouncedArrowIsARealArrowThatCurvesOntoTheFoe() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    RangedMob golem = golems.golem(0.5D, 6.5D);
    golem.setTarget(zombie);

    try (StandInBolts bolts = StandInBolts.install()) {
      FakeProjectile arrow = archery.loose();
      bench.adapt.post(new ProjectileHitEvent(arrow, golem, null, null));
      FakeProjectile bounced = flying(arrow);
      Vec3 foe = zombie.location().add(0D, zombie.height() * 0.5D, 0D).position();
      double closest = bounced.location().position().distance(foe);
      for (int tick = 0; tick < 20 && closest > 1D; tick++) {
        bench.advance(1);
        Vec3 before = bounced.location().position();
        bounced.moveTo(bounced.location().add(bounced.velocity()));
        closest = Math.min(closest, passBy(before, bounced.location().position(), foe));
      }

      assertThat(bolts.requests()).isZero();
      assertThat(bounced.type()).isEqualTo(arrow.type());
      assertThat(closest).isLessThan(1D);
      Vec3 heading = bounced.velocity().normalize();
      assertThat((double) bounced.yaw()).isCloseTo(Math.toDegrees(Math.atan2(heading.x(), heading.z())), within(0.5D));
    }
  }

  @Test
  void aLoyalTridentIsTurnedInPlaceAndLeftToReturnAfterItsHit() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    RangedMob golem = golems.golem(0.5D, 6.5D);
    golem.setTarget(zombie);
    FakeProjectile trident = bench.world.add(new FakeProjectile(Id.minecraft("trident"), bench.player.eyeLocation()));
    trident.setShooter(bench.player);
    FakeItem loyal = new FakeItem(Id.minecraft("trident"), 1);
    loyal.setEnchantment(Id.minecraft("loyalty"), 3);
    trident.setItem(loyal);
    trident.setVelocity(new Vec3(0D, 0D, 2.5D));

    ProjectileHitEvent hit = bench.adapt.post(new ProjectileHitEvent(trident, golem, null, null));
    bench.advance(1);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(trident.isValid()).isTrue();
    assertThat(trident.velocity().x()).isGreaterThan(0D);
    for (EntityRef entity : bench.world.entities()) {
      assertThat(entity instanceof FakeProjectile other && other != trident && other.isValid()).isFalse();
    }

    Vec3 bounceBack = new Vec3(-0.01D, -0.1D, -0.01D);
    trident.setVelocity(bounceBack);
    bench.advance(3);

    assertThat(trident.isValid()).isTrue();
    assertThat(trident.velocity()).isEqualTo(bounceBack);
    assertThat(trident.item().enchantmentLevel(Id.minecraft("loyalty"))).isEqualTo(3);
  }

  @Test
  void aGolemWithNoFoeOnlyLetsTheArrowPass() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    RangedMob golem = golems.golem(0.5D, 6.5D);
    FakeProjectile arrow = archery.loose();

    bench.adapt.post(new ProjectileHitEvent(arrow, golem, null, null));

    assertThat(arrow.isValid()).isTrue();
  }

  @Test
  void aStrangersGolemIsAnOrdinaryTarget() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 3);
    RangedMob stranger = bench.world.add(new RangedMob(Id.minecraft("iron_golem"),
        zombie.location().add(-8D, 0D, 0D)));
    stranger.setTarget(zombie);

    ProjectileHitEvent hit = bench.adapt.post(new ProjectileHitEvent(archery.loose(), stranger, null, null));

    assertThat(hit.isCancelled()).isFalse();
  }

  /** Closest the step from {@code from} to {@code to} comes to {@code point}. */
  private static double passBy(Vec3 from, Vec3 to, Vec3 point) {
    Vec3 step = to.subtract(from);
    double length = step.lengthSquared();
    double along = length <= 1.0E-9D ? 0D : Math.max(0D, Math.min(1D, point.subtract(from).dot(step) / length));
    return from.add(step.multiply(along)).distance(point);
  }

  private FakeProjectile flying(FakeProjectile before) {
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof FakeProjectile arrow && arrow.isValid() && arrow != before) {
        return arrow;
      }
    }
    throw new AssertionError("no bounced arrow");
  }
}
