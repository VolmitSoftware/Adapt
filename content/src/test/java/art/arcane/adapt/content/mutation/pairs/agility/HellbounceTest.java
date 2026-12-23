package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.pairs.AfterHit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ExplosionPrimeEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Nether, first ability: Hellbounce returns sidestepped fire shots to their shooter. */
class HellbounceTest {
  private static final double HIT = 6D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSidesteppedFireballFliesBackAtTheLevelMultiplierAndSetsTheGhastBurning() {
    learn(1);
    sprint();
    AgilityMob ghast = AgilityMob.at(bench, "ghast", 0.5D, 10.5D);
    FakeProjectile fireball = shot(ghast, "fireball");

    EntityDamageByEntityEvent struck = hit(fireball, ghast);

    assertThat(struck.isCancelled()).isTrue();
    assertThat(fireball.shooter()).isSameAs(bench.player);
    assertThat(fireball.velocity().z()).isPositive();
    EntityDamageByEntityEvent back = landOn(ghast, fireball);
    assertThat(back.damage()).isCloseTo(HIT * 1.5D, within(1.0E-9D));
    assertThat(ghast.fireTicks()).isPositive();
  }

  @Test
  void aFireballSpentOnTheHitComesBackAsALiveOneThatHurtsTheGhast() {
    learn(1);
    sprint();
    AgilityMob ghast = AgilityMob.at(bench, "ghast", 0.5D, 10.5D);
    FakeProjectile fireball = shot(ghast, "fireball");

    hit(fireball, ghast);
    ExplosionPrimeEvent onThePlayer = AfterHit.burst(bench, fireball);
    bench.advance(1);

    assertThat(onThePlayer.isCancelled()).as("no blast on the player who sidestepped").isTrue();
    FakeProjectile back = AfterHit.only(bench, "fireball");
    assertThat(back.shooter()).isSameAs(bench.player);
    assertThat(back.velocity().z()).isGreaterThan(1D);
    assertThat(landOn(ghast, back).damage()).isCloseTo(HIT * 1.5D, within(1.0E-9D));
    assertThat(ghast.fireTicks()).isPositive();
    assertThat(AfterHit.burst(bench, back).isCancelled()).as("the returned fireball bursts").isFalse();
  }

  @Test
  void theTopLevelReturnsTwoAndAHalfTimesTheDamage() {
    learn(3);
    sprint();
    AgilityMob blaze = AgilityMob.at(bench, "blaze", 0.5D, 8.5D);
    FakeProjectile charge = shot(blaze, "small_fireball");

    hit(charge, blaze);

    assertThat(landOn(blaze, charge).damage()).isCloseTo(HIT * 2.5D, within(1.0E-9D));
  }

  @Test
  void aWitherSkullIsSidesteppedButNeverReflected() {
    learn(3);
    sprint();
    AgilityMob wither = AgilityMob.at(bench, "wither", 0.5D, 8.5D);
    FakeProjectile skull = shot(wither, "wither_skull");
    Vec3 before = skull.velocity();

    EntityDamageByEntityEvent struck = hit(skull, wither);

    assertThat(struck.isCancelled()).isTrue();
    assertThat(skull.shooter()).isSameAs(wither);
    assertThat(skull.velocity()).isEqualTo(before);
  }

  @Test
  void aPlayersFlameArrowComesBackAtItsOwnDamageOnlyWhileSprinting() {
    learn(3);
    bench.world.environment(Environment.NETHER, 1L);
    FakePlayer archer = bench.platform.player("Archer", 0.5D, SignatureBench.Y, 8.5D);

    walk();
    FakeProjectile walking = burningArrow(archer);
    assertThat(hit(walking, archer).isCancelled()).isFalse();
    assertThat(walking.shooter()).isSameAs(archer);

    sprint();
    FakeProjectile sprinting = burningArrow(archer);
    assertThat(hit(sprinting, archer).isCancelled()).isTrue();
    assertThat(sprinting.shooter()).isSameAs(bench.player);
    assertThat(landOn(archer, sprinting).damage()).isCloseTo(HIT, within(1.0E-9D));
  }

  @Test
  void theWalkingSidestepWorksOnlyInTheNether() {
    learn(1);
    walk();
    AgilityMob ghast = AgilityMob.at(bench, "ghast", 0.5D, 10.5D);

    FakeProjectile overworld = shot(ghast, "fireball");
    assertThat(hit(overworld, ghast).isCancelled()).isFalse();
    assertThat(overworld.shooter()).isSameAs(ghast);

    bench.world.environment(Environment.NETHER, 1L);
    FakeProjectile nether = shot(ghast, "fireball");
    assertThat(hit(nether, ghast).isCancelled()).isTrue();
    assertThat(nether.shooter()).isSameAs(bench.player);
  }

  @Test
  void aPlainArrowIsSidesteppedButNotReturned() {
    learn(3);
    sprint();
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 8.5D);
    FakeProjectile arrow = shot(skeleton, "arrow");

    assertThat(hit(arrow, skeleton).isCancelled()).isTrue();
    assertThat(arrow.shooter()).isSameAs(skeleton);
  }

  @Test
  void withoutTheMutationAFireballIsNeverReturned() {
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
    AgilityParents.catReflexesAlwaysDodge(bench);
    sprint();
    AgilityMob ghast = AgilityMob.at(bench, "ghast", 0.5D, 10.5D);
    FakeProjectile fireball = shot(ghast, "fireball");

    hit(fireball, ghast);

    assertThat(fireball.shooter()).isSameAs(ghast);
  }

  private FakeProjectile shot(EntityRef shooter, String type) {
    FakeProjectile shot = bench.world.add(new FakeProjectile(Id.minecraft(type), bench.player.location().add(0D, 1D, 1D)));
    shot.setShooter(shooter);
    shot.setVelocity(new Vec3(0D, 0D, -1.2D));
    return shot;
  }

  private FakeProjectile burningArrow(EntityRef shooter) {
    FakeProjectile arrow = shot(shooter, "arrow");
    arrow.setFireTicks(100);
    return arrow;
  }

  private EntityDamageByEntityEvent hit(FakeProjectile shot, EntityRef shooter) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, shot, shooter, DamageCause.PROJECTILE,
        shot.type(), HIT, false, FinalDamage.IDENTITY));
  }

  private EntityDamageByEntityEvent landOn(FakeLiving target, FakeProjectile shot) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, shot, bench.player, DamageCause.PROJECTILE,
        shot.type(), HIT, false, FinalDamage.IDENTITY));
  }

  private void sprint() {
    bench.player.setSprinting(true);
    AgilityParents.move(bench);
  }

  private void walk() {
    bench.player.setSprinting(false);
    AgilityParents.move(bench);
  }

  private void learn(int level) {
    bench.ability("agility", "nether", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
    AgilityParents.catReflexesAlwaysDodge(bench);
  }
}
