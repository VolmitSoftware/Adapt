package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Hunter, first ability: Homing Draught bends a brewed splash toward prey you hurt. */
class HomingDraughtTest {
  private static final double SPEED = 0.5D;
  private static final double EYE = SignatureBench.Y + 0.9D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private boolean mutated;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillHunter.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    HomingDraught.clear();
    bench.close();
  }

  private void homing(int level) {
    if (mutated) {
      bench.kit.learn("brewing", "hunter", AbilitySlot.FIRST, level);
    } else {
      bench.ability("brewing", "hunter", AbilitySlot.FIRST, level);
      mutated = true;
    }
  }

  private FakeLiving zombieAt(double x, double z) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
  }

  private void wound(LivingRef prey) {
    bench.adapt.post(new EntityDamageByEntityEvent(prey, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
  }

  /** A brewed splash thrown from the middle of the bench row straight along +Z. */
  private FakeProjectile throwBottle(ItemRef potion) {
    FakeProjectile bottle = new FakeProjectile(potion.type(), new Loc(bench.world, 0.5D, EYE, 0.5D));
    bottle.setShooter(bench.player);
    bottle.setItem(potion);
    bench.world.add(bottle);
    bottle.setOnGround(false);
    bottle.setVelocity(new Vec3(0D, 0D, SPEED));
    bench.adapt.post(new ProjectileLaunchEvent(bottle));
    return bottle;
  }

  private FakeProjectile throwBrewed() {
    return throwBottle(BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));
  }

  private static double turned(FakeProjectile bottle) {
    Vec3 v = bottle.velocity();
    return Math.toDegrees(Math.atan2(v.x(), v.z()));
  }

  @Test
  void aBottleBendsTowardPreyYouHurtAndKeepsItsSpeed() {
    homing(1);
    FakeLiving prey = zombieAt(2.5D, 6.5D);
    wound(prey);
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.HOMING_DRAUGHT);

    FakeProjectile bottle = throwBrewed();
    bench.advance(2);

    assertThat(bottle.velocity().x()).isGreaterThan(0.01D);
    assertThat(bottle.velocity().length()).isCloseTo(SPEED, within(1.0E-6D));
    assertThat(cues).hasSize(1);
  }

  @Test
  void creaturesYouNeverHurtAreIgnored() {
    homing(3);
    zombieAt(2.5D, 6.5D);

    FakeProjectile bottle = throwBrewed();
    bench.advance(4);

    assertThat(bottle.velocity()).isEqualTo(new Vec3(0D, 0D, SPEED));
  }

  @Test
  void preyHurtMoreThanTenSecondsAgoIsIgnored() {
    homing(3);
    FakeLiving prey = zombieAt(2.5D, 6.5D);
    wound(prey);
    bench.advance(201);

    FakeProjectile bottle = throwBrewed();
    bench.advance(4);

    assertThat(bottle.velocity()).isEqualTo(new Vec3(0D, 0D, SPEED));
  }

  @Test
  void preyOnStalkersTrailIsFollowedWithoutAFreshHit() {
    homing(1);
    FakeLiving prey = zombieAt(2.5D, 6.5D);
    bench.platform.host().track(prey);
    assertThat(bench.upgrade("hunter", StalkersTrail.class, 1).refresh(bench.player, prey)).isTrue();

    FakeProjectile bottle = throwBrewed();
    bench.advance(2);

    assertThat(bottle.velocity().x()).isGreaterThan(0.01D);
  }

  @Test
  void theConeWidensWithLevel() {
    FakeLiving prey = zombieAt(3.17D, 6.5D);
    homing(1);
    wound(prey);
    FakeProjectile narrow = throwBrewed();
    bench.advance(4);
    assertThat(narrow.velocity().x()).isZero();

    homing(2);
    FakeProjectile wide = throwBrewed();
    bench.advance(4);
    assertThat(wide.velocity().x()).isGreaterThan(0.01D);
  }

  @Test
  void aTargetBeyondTheConeOfTheTopLevelIsIgnored() {
    homing(3);
    FakeLiving prey = zombieAt(4.5D, 6.5D);
    wound(prey);

    FakeProjectile bottle = throwBrewed();
    bench.advance(4);

    assertThat(bottle.velocity().x()).isZero();
  }

  @Test
  void theRangeGrowsWithLevel() {
    FakeLiving prey = zombieAt(0.5D, 10.5D);
    homing(1);
    wound(prey);
    FakeProjectile near = throwBrewed();
    bench.advance(2);
    assertThat(near.velocity().length()).isCloseTo(SPEED, within(1.0E-6D));
    assertThat(near.velocity().y()).isZero();

    prey.moveTo(new Loc(bench.world, 3.5D, SignatureBench.Y, 10.5D));
    homing(2);
    FakeProjectile far = throwBrewed();
    bench.advance(2);
    assertThat(far.velocity().x()).isGreaterThan(0.01D);
  }

  @Test
  void aBottleSomeoneElseBrewedIsNotSteered() {
    homing(3);
    FakeLiving prey = zombieAt(2.5D, 6.5D);
    wound(prey);
    ItemRef theirs = Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("poison"));
    Brews.stamp(theirs, UUID.randomUUID());

    FakeProjectile bottle = throwBottle(theirs);
    bench.advance(4);

    assertThat(bottle.velocity().x()).isZero();
  }

  @Test
  void yourOwnPetIsNeverSteeredAt() {
    homing(3);
    FakeLiving wolf = BrewTestKit.pet(bench, 2.5D);
    wolf.moveTo(new Loc(bench.world, 2.5D, SignatureBench.Y, 6.5D));
    wound(wolf);

    FakeProjectile bottle = throwBrewed();
    bench.advance(4);

    assertThat(bottle.velocity().x()).isZero();
  }

  @Test
  void playersAreTurnedOntoMoreGentlyThanCreatures() {
    homing(3);
    FakeLiving creature = zombieAt(3.5D, 14.5D);
    wound(creature);
    FakeProjectile atCreature = throwBrewed();
    bench.advance(2);
    double creatureTurn = turned(atCreature);
    creature.moveTo(new Loc(bench.world, 40D, SignatureBench.Y, 40D));

    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 3.5D, SignatureBench.Y, 14.5D)));
    wound(rival);
    FakeProjectile atPlayer = throwBrewed();
    bench.advance(2);
    double playerTurn = turned(atPlayer);

    assertThat(creatureTurn).isCloseTo(10D, within(1.0E-6D));
    assertThat(playerTurn).isGreaterThan(0D).isLessThan(creatureTurn * 0.5D);
  }
}
