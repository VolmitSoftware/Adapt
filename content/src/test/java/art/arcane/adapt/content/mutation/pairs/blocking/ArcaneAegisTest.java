package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.pairs.ExperiencePoints;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Enchanting, first ability: Arcane Aegis stops what a shield cannot for experience points. */
class ArcaneAegisTest {
  private static final int Y = SignatureBench.Y;
  private static final Id INDIRECT_MAGIC = Id.minecraft("indirect_magic");
  private static final Id SONIC_BOOM = Id.minecraft("sonic_boom");

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "enchanting", SkillEnchanting.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aHarmingSplashFromTheFrontIsStoppedForFourPointsPerDamage() {
    shield.ability(AbilitySlot.FIRST, 1, ArcaneAegis.class);
    raised(10);

    EntityDamageByEntityEvent hit = splash(6D);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(spent(10)).isEqualTo(24);
  }

  @Test
  void theTopLevelPaysTwoPointsPerDamage() {
    shield.ability(AbilitySlot.FIRST, 3, ArcaneAegis.class);
    raised(10);

    EntityDamageByEntityEvent hit = splash(6D);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(spent(10)).isEqualTo(12);
  }

  @Test
  void theMiddleLevelPaysThreePointsPerDamage() {
    shield.ability(AbilitySlot.FIRST, 2, ArcaneAegis.class);
    raised(10);

    splash(6D);

    assertThat(spent(10)).isEqualTo(18);
  }

  @Test
  void aSonicBoomFromTheFrontIsStoppedButNotFromBehind() {
    shield.ability(AbilitySlot.FIRST, 1, ArcaneAegis.class);
    raised(30);
    FakeLiving ahead = living("warden", 4D);
    FakeLiving behind = living("warden", -4D);

    EntityDamageByEntityEvent front = hit(ahead, ahead, DamageCause.SONIC_BOOM, SONIC_BOOM, 10D);
    assertThat(front.isCancelled()).isTrue();
    int after = points();

    EntityDamageByEntityEvent back = hit(behind, behind, DamageCause.SONIC_BOOM, SONIC_BOOM, 10D);
    assertThat(back.isCancelled()).isFalse();
    assertThat(back.damage()).isEqualTo(10D);
    assertThat(points()).isEqualTo(after);
  }

  @Test
  void evokerFangsAreStoppedWhenFacingTheEvokerWhereverTheFangsRise() {
    shield.ability(AbilitySlot.FIRST, 1, ArcaneAegis.class);
    raised(10);
    FakeLiving evoker = living("evoker", 5D);
    FakeEntity fangs = shield.bench.world.add(new FakeEntity(Id.minecraft("evoker_fangs"), at(-0.5D)));

    EntityDamageByEntityEvent hit = hit(fangs, evoker, DamageCause.MAGIC, INDIRECT_MAGIC, 6D);

    assertThat(hit.isCancelled()).isTrue();
  }

  @Test
  void evokerFangsFromAnEvokerBehindAreNotStopped() {
    shield.ability(AbilitySlot.FIRST, 1, ArcaneAegis.class);
    raised(10);
    FakeLiving evoker = living("evoker", -5D);
    FakeEntity fangs = shield.bench.world.add(new FakeEntity(Id.minecraft("evoker_fangs"), at(1D)));

    EntityDamageByEntityEvent hit = hit(fangs, evoker, DamageCause.MAGIC, INDIRECT_MAGIC, 6D);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(spent(10)).isZero();
  }

  @Test
  void anExplosionIsLeftToTheShieldAndCostsNothing() {
    shield.ability(AbilitySlot.FIRST, 3, ArcaneAegis.class);
    raised(10);
    FakeLiving creeper = living("creeper", 2D);

    EntityDamageByEntityEvent hit = hit(creeper, creeper, DamageCause.ENTITY_EXPLOSION, Id.minecraft("explosion"), 12D);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(hit.damage()).isEqualTo(12D);
    assertThat(spent(10)).isZero();
  }

  @Test
  void poisonIsNeverStoppedThoughItIsMagic() {
    shield.ability(AbilitySlot.FIRST, 3, ArcaneAegis.class);
    raised(10);
    FakeLiving witch = living("witch", 2D);

    EntityDamageByEntityEvent hit = hit(witch, witch, DamageCause.POISON, Id.minecraft("magic"), 1D);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(spent(10)).isZero();
  }

  @Test
  void tooFewPointsStopWhatTheyCanPayFor() {
    shield.ability(AbilitySlot.FIRST, 1, ArcaneAegis.class);
    raised(1);

    EntityDamageByEntityEvent hit = splash(6D);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(hit.damage()).isCloseTo(6D - (7D / 4D), within(1.0E-6D));
    assertThat(points()).isZero();
  }

  @Test
  void levelFiftyAndLevelFivePayTheSamePointsPerDamage() {
    shield.ability(AbilitySlot.FIRST, 1, ArcaneAegis.class);
    raised(50);
    splash(6D);
    int high = spent(50);

    raised(5);
    splash(6D);

    assertThat(high).isEqualTo(24);
    assertThat(spent(5)).isEqualTo(24);
  }

  @Test
  void aLoweredShieldStopsNothing() {
    shield.ability(AbilitySlot.FIRST, 3, ArcaneAegis.class);
    raised(10);
    shield.bench.player.setBlocking(false);

    EntityDamageByEntityEvent hit = splash(6D);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(spent(10)).isZero();
  }

  private void raised(int level) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.bench.player.setLevel(level);
    shield.bench.player.setExpProgress(0F);
  }

  /** A splash of Harming thrown by a witch, breaking two blocks in front of the player. */
  private EntityDamageByEntityEvent splash(double damage) {
    FakeLiving witch = living("witch", 6D);
    FakeProjectile potion = shield.bench.world.add(new FakeProjectile(Id.minecraft("splash_potion"), at(2D)));
    potion.setShooter(witch);
    return hit(potion, witch, DamageCause.MAGIC, INDIRECT_MAGIC, damage);
  }

  private EntityDamageByEntityEvent hit(EntityRef damager, EntityRef causing, DamageCause cause, Id type, double damage) {
    return BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(shield.bench.player, damager, causing,
        cause, type, damage, false, FinalDamage.IDENTITY));
  }

  private FakeLiving living(String type, double z) {
    return shield.bench.world.add(new FakeLiving(Id.minecraft(type), at(z)));
  }

  private Loc at(double z) {
    return new Loc(shield.bench.world, 0.5D, Y, 0.5D + z);
  }

  private int points() {
    return ExperiencePoints.pointsAt(shield.bench.player.level())
        + Math.round(shield.bench.player.expProgress() * ExperiencePoints.pointsToNext(shield.bench.player.level()));
  }

  private int spent(int level) {
    return ExperiencePoints.pointsAt(level) - points();
  }
}
