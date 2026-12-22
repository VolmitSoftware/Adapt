package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.axe.AxeSmash;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Agility, first ability: Momentum Smash turns a dash landing with an axe into a forward smash. */
class MomentumSmashTest {
  @TempDir
  Path data;

  private AxesAgilityRig rig;

  @BeforeEach
  void start() {
    rig = new AxesAgilityRig(data);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aDashLandingWithAnAxeSmashesTheConeOnceWithItsOwnNumbers() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 1);
    FakeLiving zombie = zombieAt(4.5D);

    rig.dash();
    rig.land(0.4D);
    double first = zombie.damageTaken();
    double landed = expected(zombie, 5D * 1.25D, 4D);
    rig.land(0.4D);

    assertThat(first).isCloseTo(landed, within(1.0E-6D));
    assertThat(zombie.damageTaken()).isEqualTo(first);
    assertThat(zombie.velocity().z()).isPositive();
    assertThat(rig.player.hasEffect(Id.minecraft("speed"))).isTrue();
  }

  @Test
  void theTopLevelHitsHarderAndReachesFarther() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 3);
    FakeLiving zombie = zombieAt(7D);

    rig.dash();
    rig.land(0.4D);

    assertThat(zombie.damageTaken()).isCloseTo(expected(zombie, 9D * 1.75D, 6D), within(1.0E-6D));
  }

  @Test
  void aLandingWithNoCreatureInTheConeSpendsNoCooldown() throws ReflectiveOperationException {
    MutationAdaptation ability = rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 1);
    FakeLiving behind = zombieAt(-2D);

    rig.dash();
    rig.land(0.4D);

    assertThat(behind.damageTaken()).isZero();
    assertThat(rig.cooldownLeft(ability.getId())).isZero();
  }

  @Test
  void aSkyrunnerDashLandsTheSameSmash() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 1);
    FakeLiving zombie = zombieAt(3.5D);
    rig.skyrunner(1);

    rig.click();
    rig.land(0.4D);

    assertThat(zombie.damageTaken()).isCloseTo(expected(zombie, 5D * 1.25D, 4D), within(1.0E-6D));
  }

  @Test
  void aSneakingClickInTheAirThrowsAndDoesNotDash() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 1);
    rig.axes.bench.upgrade("axes", Worldsplitter.class, 1);
    Skyrunner sky = rig.skyrunner(1);
    rig.player.setSneaking(true);

    rig.click();

    assertThat(rig.thrownAxe()).isNotNull();
    assertThat(sky.charges.get(rig.player.uuid())).isEqualTo(1);
  }

  @Test
  void aPlainClickInTheAirDashesAndKeepsTheAxe() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 1);
    rig.axes.bench.upgrade("axes", Worldsplitter.class, 1);
    Skyrunner sky = rig.skyrunner(1);

    rig.click();

    assertThat(rig.thrownAxe()).isNull();
    assertThat(sky.charges.get(rig.player.uuid())).isZero();
    assertThat(rig.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_axe"));
  }

  @Test
  void aPlainClickInTheAirThatCannotDashThrows() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 1);
    rig.axes.bench.upgrade("axes", Worldsplitter.class, 1);
    rig.skyrunner(0);

    rig.click();

    assertThat(rig.thrownAxe()).isNotNull();
  }

  @Test
  void aWalkingPaceLandingAddsNoSpeedBonus() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 3);
    FakeLiving zombie = zombieAt(4.5D);

    rig.dash();
    rig.land(0.216D);

    assertThat(zombie.damageTaken()).isCloseTo(expected(zombie, 9D, 6D), within(1.0E-6D));
  }

  @Test
  void speedPastSprintAddsNothingMore() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 3);
    FakeLiving zombie = zombieAt(8D);

    rig.dash();
    rig.land(2D);

    assertThat(zombie.damageTaken()).isCloseTo(expected(zombie, 9D * 1.75D, 6D), within(1.0E-6D));
  }

  @Test
  void aPlayerInTheConeTakesAtMostAQuarterMore() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 3);
    FakePlayer rival = rig.axes.bench.platform.player("Rival", 0.5D, 61D, 4.5D);

    rig.dash();
    rig.land(0.4D);

    assertThat(rival.damageTaken()).isCloseTo(expected(rival, 9D * 1.25D, 6D), within(1.0E-6D));
  }

  @Test
  void aPlayerUnderNoPvpIsNotHit() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 3);
    FakePlayer rival = rig.axes.bench.platform.player("Rival", 0.5D, 61D, 4.5D);

    AxesAgilityRig.withoutPvp(() -> {
      rig.dash();
      rig.land(0.4D);
    });

    assertThat(rival.damageTaken()).isZero();
  }

  @Test
  void theCooldownHalvesAtSprintSpeed() throws ReflectiveOperationException {
    MutationAdaptation ability = rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 1);
    zombieAt(4.5D);

    rig.dash();
    rig.land(0.4D);

    assertThat(rig.cooldownLeft(ability.getId())).isBetween(3_000L, 4_000L);
  }

  @Test
  void theCooldownStaysWholeBelowSprintSpeed() throws ReflectiveOperationException {
    MutationAdaptation ability = rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 1);
    zombieAt(4.5D);

    rig.dash();
    rig.land(0.25D);

    assertThat(rig.cooldownLeft(ability.getId())).isBetween(7_000L, 8_000L);
  }

  @Test
  void aFallOrAGroundSmashGestureWithoutADashDoesNothing() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.FIRST, 3);
    FakeLiving zombie = zombieAt(3.5D);
    rig.player.setFallDistance(8F);

    rig.land(0.4D);
    rig.axes.smash();
    rig.axes.bench.advance(3);

    assertThat(zombie.damageTaken()).isZero();
  }

  private FakeLiving zombieAt(double z) {
    FakeLiving zombie = MutationKit.zombie(rig.axes.bench.world, 0.5D, 61D, z);
    zombie.setAttributeBase(Attributes.KNOCKBACK_RESISTANCE, 0D);
    return zombie;
  }

  /** The cone's falloff from {@code top} at the feet to 40% at {@code depth}, at the creature's distance. */
  private double expected(FakeLiving target, double top, double depth) {
    double distance = Math.sqrt(target.location().distanceSquared(rig.player.location()));
    return AxeSmash.falloffValue(top, top * 0.4D, distance, depth);
  }
}
