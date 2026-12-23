package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ExplosionPrimeEvent;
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
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ProjectileReturnTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PairAbility<?> owner;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    owner = SafeTeleportTest.owner(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aReversedArrowFliesAtItsShooterWithItsDamageScaled() {
    FakeLiving skeleton = SafeTeleportTest.creature(bench, "skeleton", 8D);
    FakeProjectile arrow = arrow(3D, skeleton);
    arrow.setVelocity(new Vec3(-1.5D, 0D, 0D));

    assertThat(ProjectileReturn.reverse(owner, arrow, bench.player, skeleton, 1.5D)).isTrue();

    assertThat(arrow.shooter()).isSameAs(bench.player);
    assertThat(arrow.velocity().x()).isGreaterThan(0D);
    assertThat(arrow.velocity().length()).isCloseTo(1.5D, within(1.0E-6D));
    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(skeleton, arrow, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, null);
    new ProjectileReturn.Scale().on(hit);
    assertThat(hit.damage()).isEqualTo(6D);
  }

  @Test
  void aReturnedArrowKeepsItsCourseThoughTheGameDropsItOffItsTarget() {
    FakeLiving skeleton = SafeTeleportTest.creature(bench, "skeleton", 8D);
    FakeProjectile arrow = arrow(3D, skeleton);
    arrow.setVelocity(new Vec3(-1.5D, 0D, 0D));

    ProjectileReturn.reverse(owner, arrow, bench.player, skeleton, 1D);
    AfterHit.dropOff(arrow);
    bench.advance(1);

    assertThat(arrow.isValid()).isTrue();
    assertThat(arrow.velocity().x()).isPositive();
    assertThat(arrow.velocity().length()).isCloseTo(1.5D, within(1.0E-6D));
  }

  @Test
  void aTridentSpentOnItsHitFliesBackAsAFreshOneStillItsThrowers() {
    FakeLiving drowned = SafeTeleportTest.creature(bench, "drowned", 8D);
    FakeProjectile trident = bench.world.add(new FakeProjectile(Id.minecraft("trident"),
        new Loc(bench.world, 3D, SignatureBench.Y + 1D, 0.5D)));
    trident.setShooter(drowned);
    trident.setVelocity(new Vec3(-1.5D, 0D, 0D));

    ProjectileReturn.reverse(owner, trident, bench.player, drowned, 1D);
    AfterHit.dropOff(trident);
    bench.advance(1);

    FakeProjectile back = AfterHit.only(bench, "trident");
    assertThat(back).isNotSameAs(trident);
    assertThat(back.shooter()).isSameAs(drowned);
    assertThat(back.velocity().x()).isPositive();
  }

  @Test
  void anArrowAnotherAbilityTookOutOfTheAirIsNotPutBack() {
    FakeLiving skeleton = SafeTeleportTest.creature(bench, "skeleton", 8D);
    FakeProjectile arrow = arrow(3D, skeleton);

    ProjectileReturn.reverse(owner, arrow, bench.player, skeleton, 1D);
    arrow.remove();
    bench.advance(1);

    assertThat(bench.world.entities()).noneMatch((EntityRef entity) -> entity.type().equals(Id.minecraft("arrow")));
  }

  @Test
  void aFireballThatAlreadyBurstIsNotReturned() {
    FakeLiving ghast = SafeTeleportTest.creature(bench, "ghast", 8D);
    FakeProjectile fireball = bench.world.add(new FakeProjectile(Id.minecraft("fireball"),
        new Loc(bench.world, 3D, SignatureBench.Y + 1D, 0.5D)));
    fireball.setShooter(ghast);
    bench.adapt.post(new ExplosionPrimeEvent(fireball, 1F, true));

    assertThat(ProjectileReturn.reverse(owner, fireball, bench.player, ghast, 1D)).isFalse();
  }

  @Test
  void aProjectileIsNeverReturnedTwice() {
    FakeLiving skeleton = SafeTeleportTest.creature(bench, "skeleton", 8D);
    FakeProjectile arrow = arrow(3D, skeleton);

    assertThat(ProjectileReturn.reverse(owner, arrow, bench.player, skeleton, 1D)).isTrue();

    assertThat(ProjectileReturn.reverse(owner, arrow, bench.player, skeleton, 1D)).isFalse();
    assertThat(ProjectileReturn.alongPath(owner, bench.player, arrow, path(8D, 2D), 2, 4D, (LivingRef hit) -> { }))
        .isFalse();
  }

  @Test
  void aPathReturnStrikesEachCreatureOnceAndSparesAllies() {
    FakeLiving near = SafeTeleportTest.creature(bench, "zombie", 3D);
    FakeLiving far = SafeTeleportTest.creature(bench, "zombie", 6D);
    FakeLiving pet = SafeTeleportTest.creature(bench, "wolf", 5D);
    pet.trait(EntityTrait.TAMEABLE);
    pet.setTameOwner(bench.player.uuid());
    FakeProjectile arrow = arrow(10D, bench.player);
    List<LivingRef> struck = new ArrayList<>();

    assertThat(ProjectileReturn.alongPath(owner, bench.player, arrow, path(10D, 1D), 3, 4D, struck::add)).isTrue();
    assertThat(arrow.hasGravity()).isFalse();
    bench.advance(6);

    assertThat(struck).containsExactly(far, near);
    assertThat(near.damageTaken()).isEqualTo(4D);
    assertThat(far.damageTaken()).isEqualTo(4D);
    assertThat(pet.damageTaken()).isZero();
    assertThat(arrow.location().x()).isEqualTo(1D);
    assertThat(arrow.hasGravity()).isTrue();
  }

  @Test
  void aPathReturnStopsAtAWall() {
    FakeLiving beyond = SafeTeleportTest.creature(bench, "zombie", 3D);
    bench.world.set(5, SignatureBench.Y + 1, 0, "stone");
    FakeProjectile arrow = arrow(9D, bench.player);

    ProjectileReturn.alongPath(owner, bench.player, arrow, path(9D, 1D), 2, 4D, (LivingRef hit) -> { });
    bench.advance(4);

    assertThat(beyond.damageTaken()).isZero();
    assertThat(arrow.location().x()).isGreaterThan(5D);
  }

  private FakeProjectile arrow(double x, LivingRef shooter) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, x, SignatureBench.Y + 1D, 0.5D)));
    arrow.setShooter(shooter);
    return arrow;
  }

  private List<Loc> path(double from, double to) {
    List<Loc> points = new ArrayList<>();
    for (double x = from; x >= to; x -= 1D) {
      points.add(new Loc(bench.world, x, SignatureBench.Y + 1D, 0.5D));
    }
    return points;
  }
}
