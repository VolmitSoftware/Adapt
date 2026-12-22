package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Agility, first ability: running pets sidestep at your Untouchable rate and Blood Bond reaches farther. */
class QuickstepPackTest {
  @TempDir
  Path data;

  private PetBench pets;
  private Untouchable untouchable;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillAgility.class, "agility", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aRunningPetDodgesAtTheUntouchableRateTimesTheShare() {
    ready(1, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    int dodged = dodges(wolf, 300);

    assertThat(dodged).as("0.5 times 0.6 of 300 shots").isBetween(50, 135);
  }

  @Test
  void aHigherLevelDodgesMore() {
    ready(3, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    int dodged = dodges(wolf, 300);

    assertThat(dodged).as("0.5 times 1.0 of 300 shots").isBetween(105, 195);
  }

  @Test
  void aStandingPetNeverDodges() {
    ready(3, 3);
    dodgeEverything();
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    int dodged = 0;
    for (int i = 0; i < 20; i++) {
      dodged += shootPet(wolf).isCancelled() ? 1 : 0;
    }

    assertThat(dodged).isZero();
  }

  @Test
  void aDodgeSendsTheQuickstepAtThePetsFeetWithItsDirectionAndSpecies() {
    ready(3, 3);
    dodgeEverything();
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      running(wolf);
      shootPet(wolf);

      TamingCueSpy.Sent sent = cues.named("quickstep").getFirst();
      assertThat(sent.at().y()).isEqualTo(wolf.location().y());
      assertThat(sent.args().has("direction")).isTrue();
      assertThat(sent.args().flag("save")).isFalse();
      assertThat(sent.args().id("species", null)).isEqualTo(Id.minecraft("wolf"));
    }
  }

  @Test
  void aDodgeByAPetWithinSixteenBlocksSendsYouSprinting() {
    ready(3, 3);
    dodgeEverything();
    PetMob wolf = pets.wolf(3.5D, 0.5D);

    running(wolf);
    shootPet(wolf);

    assertThat(sprinting()).isTrue();
  }

  @Test
  void aDodgeByAPetBeyondSixteenBlocksDoesNot() {
    ready(3, 3);
    dodgeEverything();
    PetMob wolf = pets.wolf(20.5D, 0.5D);

    running(wolf);
    assertThat(shootPet(wolf).isCancelled()).isTrue();

    assertThat(sprinting()).isFalse();
  }

  @Test
  void aFallShorterThanTheRollLimitNeverHurtsAPetAndALongerOneDoes() {
    ready(1, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    assertThat(fall(wolf, 10F).isCancelled()).as("10 blocks under the limit of 12").isTrue();
    assertThat(fall(wolf, 15F).isCancelled()).as("15 blocks over it").isFalse();
  }

  @Test
  void aHigherUntouchableLevelRaisesTheFallLimit() {
    ready(1, 2);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    assertThat(fall(wolf, 19F).isCancelled()).as("19 blocks under the limit of 20").isTrue();
    assertThat(fall(wolf, 21F).isCancelled()).as("21 blocks over it").isFalse();
  }

  @Test
  void aPetAtTwentyFourBlocksTakesTheShotAtLevelThreeAndSpendsBloodBondsGate() {
    ready(3, 1);
    pets.wolf(23.5D, 0.5D);
    TamingCueSpy cues = new TamingCueSpy();
    try (cues) {
      int taken = 0;
      for (int i = 0; i < 60 && taken == 0; i++) {
        pets.bench.advance(25);
        taken += shotAtYou().isCancelled() ? 1 : 0;
      }

      assertThat(taken).isPositive();
      assertThat(pets.upgrade("taming", BloodBond.class, 1).tryIntercept(pets.player)).as("the gate is spent").isFalse();
      assertThat(shotAtYou().isCancelled()).as("a second shot inside the second lands").isFalse();
      TamingCueSpy.Sent save = cues.named("quickstep").getFirst();
      assertThat(save.args().flag("save")).isTrue();
      assertThat(save.args().has("target")).isTrue();
    }
  }

  @Test
  void aFarInterceptSendsYouSprinting() {
    ready(3, 1);
    pets.wolf(23.5D, 0.5D);
    for (int i = 0; i < 60 && !sprinting(); i++) {
      pets.bench.advance(25);
      shotAtYou();
    }

    assertThat(sprinting()).isTrue();
  }

  @Test
  void aPetPastTheLevelsReachStaysPut() {
    ready(1, 1);
    pets.wolf(20.5D, 0.5D);
    int taken = 0;
    for (int i = 0; i < 40; i++) {
      pets.bench.advance(25);
      taken += shotAtYou().isCancelled() ? 1 : 0;
    }

    assertThat(taken).as("16 blocks of reach at level 1").isZero();
  }

  @Test
  void aShotThatLandsOnYouAfterOneIsTakenIsNotTakenAgain() {
    ready(3, 1);
    pets.wolf(23.5D, 0.5D);
    for (int i = 0; i < 60 && !shotAtYou().isCancelled(); i++) {
      pets.bench.advance(25);
    }

    assertThat(shotAtYou().isCancelled()).isFalse();
  }

  @Test
  void withoutUntouchableThePackDoesNotDodgeOrShrugOffFalls() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    assertThat(dodges(wolf, 30)).isZero();
    assertThat(fall(wolf, 5F).isCancelled()).isFalse();
  }

  @Test
  void withoutBloodBondTheFarPetStaysPut() {
    pets.learn(3);
    pets.upgrade("agility", Untouchable.class, 1);
    pets.wolf(23.5D, 0.5D);
    int taken = 0;
    for (int i = 0; i < 40; i++) {
      pets.bench.advance(25);
      taken += shotAtYou().isCancelled() ? 1 : 0;
    }

    assertThat(taken).isZero();
  }

  private void ready(int level, int untouchableLevel) {
    pets.learn(level);
    untouchable = pets.upgrade("agility", Untouchable.class, untouchableLevel);
    pets.upgrade("taming", BloodBond.class, 1);
  }

  /** Makes Untouchable's dodge chance 1 at every level, so only the ability's share decides. */
  private void dodgeEverything() {
    try {
      Object config = untouchable.getConfig();
      Field base = config.getClass().getDeclaredField("dodgeChanceBase");
      Field perLevel = config.getClass().getDeclaredField("dodgeChancePerLevel");
      base.setAccessible(true);
      perLevel.setAccessible(true);
      base.set(config, 1D);
      perLevel.set(config, 0D);
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }

  /** Whether Untouchable's speed burst is on the player. */
  private boolean sprinting() {
    return !pets.player.modifiers(Attributes.MOVEMENT_SPEED).isEmpty();
  }

  private int dodges(PetMob wolf, int shots) {
    int dodged = 0;
    for (int i = 0; i < shots; i++) {
      running(wolf);
      dodged += shootPet(wolf).isCancelled() ? 1 : 0;
    }
    return dodged;
  }

  private static void running(PetMob wolf) {
    wolf.setVelocity(new Vec3(0.3D, 0D, 0D));
  }

  private EntityDamageByEntityEvent shootPet(PetMob wolf) {
    FakeProjectile arrow = pets.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(pets.bench.world, 6D, 62D, 0.5D)));
    arrow.setVelocity(new Vec3(-1D, 0D, 0D));
    return pets.bench.adapt.post(new EntityDamageByEntityEvent(wolf, arrow, arrow, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 3D, false, FinalDamage.IDENTITY));
  }

  private EntityDamageByEntityEvent shotAtYou() {
    PetMob shooter = pets.enemy("skeleton", 8.5D, 0.5D);
    FakeProjectile arrow = pets.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(pets.bench.world, 6D, 62D, 0.5D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(-1D, 0D, 0D));
    return pets.bench.adapt.post(new EntityDamageByEntityEvent(pets.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 5D, false, FinalDamage.IDENTITY));
  }

  private EntityDamageEvent fall(PetMob wolf, float blocks) {
    wolf.setFallDistance(blocks);
    return pets.bench.adapt.post(new EntityDamageEvent(wolf, DamageCause.FALL, Id.minecraft("fall"),
        Math.max(1D, blocks - 3D), FinalDamage.IDENTITY));
  }
}
