package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Hunter, first ability: Run It Down turns the last creature you hit into a quarry you chase. */
class RunItDownTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyrunner sky;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillHunter.class));
    bench.player.setFoodLevel(20);
  }

  @AfterEach
  void stop() {
    AgilityDash.homeOn(bench.player, null);
    bench.close();
  }

  @Test
  void hittingACreatureMarksItAsTheQuarry() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 8.5D);

    bench.kit.hit(bench.player, zombie, 3D, false);

    assertThat(handler().quarry(bench.player)).isSameAs(zombie);
  }

  @Test
  void aNewHitMovesTheMarkAndItRunsOutAfterFifteenSeconds() {
    learn(1);
    AgilityMob first = AgilityMob.at(bench, "zombie", 0.5D, 8.5D);
    AgilityMob second = AgilityMob.at(bench, "zombie", 4.5D, 4.5D);
    bench.kit.hit(bench.player, first, 3D, false);

    bench.kit.hit(bench.player, second, 3D, false);

    assertThat(handler().quarry(bench.player)).isSameAs(second);
    bench.advance(301);
    assertThat(handler().quarry(bench.player)).isNull();
  }

  @Test
  void anUnlearnedAbilityMarksNothing() {
    bench.kit.mutate("agility", "hunter");
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 8.5D);

    bench.kit.hit(bench.player, zombie, 3D, false);

    assertThat(handler().quarry(bench.player)).isNull();
  }

  @Test
  void sprintingAtTheQuarryHoldsTopSpeedAndSprintingAwayDoesNot() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 8.5D);
    bench.kit.hit(bench.player, zombie, 3D, false);
    bench.player.setSprinting(true);

    handler().follow(bench.player);
    assertThat(filledUntil()).isGreaterThan(System.currentTimeMillis());

    clearFill();
    zombie.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, -8.5D));
    handler().follow(bench.player);
    assertThat(filledUntil()).isZero();
  }

  @Test
  void anAirDashAimedNearAMobQuarryBendsOntoIt() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 3.5D, 8.5D);
    bench.kit.hit(bench.player, zombie, 3D, false);
    airborne(1);

    handler().follow(bench.player);

    Map<String, Double> scalars = scalars();
    assertThat(scalars).containsEntry("homeX", 3.5D).containsEntry("homeZ", 8.5D);
    assertThat(scalars.get("homeReach")).isCloseTo(2.5D, within(1.0E-9D));
  }

  @Test
  void aDashAimedAwayFromTheQuarryIsLeftStraight() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 8.5D, 2.5D);
    bench.kit.hit(bench.player, zombie, 3D, false);
    airborne(1);

    handler().follow(bench.player);

    assertThat(scalars()).isEmpty();
  }

  @Test
  void theBendOnAPlayerQuarryNeverPassesEightDegrees() {
    learn(1);
    FakePlayer rival = rival(0.5D, 8.5D);
    bench.kit.hit(bench.player, rival, 3D, false);
    airborne(1);

    handler().follow(bench.player);

    Map<String, Double> scalars = scalars();
    assertThat(scalars).containsKey("homeTurn");
    assertThat(scalars.get("homeTurn") * scalars.get("homeTicks")).isLessThanOrEqualTo(Math.toRadians(8D) + 1.0E-9D);
    assertThat(scalars.get("homeReach")).isZero();
  }

  @Test
  void aPlayerQuarryOffTheAimByMoreThanEightDegreesIsNotBentOnto() {
    learn(1);
    FakePlayer rival = rival(3.5D, 8.5D);
    bench.kit.hit(bench.player, rival, 3D, false);
    airborne(1);

    handler().follow(bench.player);

    assertThat(scalars()).isEmpty();
  }

  @Test
  void aDashThatEndsInAHitGivesItsChargeBackOnceAtLevelOne() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    bench.kit.hit(bench.player, zombie, 3D, false);
    airborne(0);

    dashAndHit(zombie);
    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(1);

    sky.charges.put(bench.player.uuid(), 0);
    dashAndHit(zombie);
    assertThat(sky.charges.get(bench.player.uuid())).isZero();
  }

  @Test
  void refundsStopAtTwoPerAirtimeAtTheTopLevelAndLandingResetsThem() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    bench.kit.hit(bench.player, zombie, 3D, false);
    airborne(0);

    for (int dash = 0; dash < 2; dash++) {
      sky.charges.put(bench.player.uuid(), 0);
      dashAndHit(zombie);
      assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(1);
    }
    sky.charges.put(bench.player.uuid(), 0);
    dashAndHit(zombie);
    assertThat(sky.charges.get(bench.player.uuid())).isZero();

    bench.player.setOnGround(true);
    AgilityParents.move(bench);
    bench.player.setOnGround(false);
    sky.charges.put(bench.player.uuid(), 0);
    dashAndHit(zombie);
    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(1);
  }

  @Test
  void aDashThatHitsSomethingElseGivesNothingBack() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    AgilityMob other = AgilityMob.at(bench, "zombie", -3.5D, 0.5D);
    bench.kit.hit(bench.player, zombie, 3D, false);
    airborne(0);
    handler().dashed(bench.player);

    bench.kit.hit(bench.player, other, 3D, false);

    assertThat(sky.charges.get(bench.player.uuid())).isZero();
  }

  @Test
  void theRampOnTheQuarryHoldsWhileYouAreNearAndLetsGoWhenYouAreFar() {
    learn(1);
    ApexPredator apex = bench.upgrade("hunter", ApexPredator.class, 3);
    AgilityMob near = AgilityMob.at(bench, "zombie", 0.5D, 8.5D);
    bench.kit.hit(bench.player, near, 3D, false);

    handler().follow(bench.player);
    assertThat(stacks(apex, near)).isGreaterThan(0);

    AgilityMob far = AgilityMob.at(bench, "zombie", 0.5D, 40.5D);
    bench.kit.hit(bench.player, far, 3D, false);
    handler().follow(bench.player);
    assertThat(stacks(apex, far)).isZero();
  }

  @Test
  void theRampHoldEndsAfterTheLevelTimeOutOfContact() {
    learn(1);
    ApexPredator apex = bench.upgrade("hunter", ApexPredator.class, 3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 8.5D);
    bench.kit.hit(bench.player, zombie, 3D, false);
    returnAfter(121);

    assertThat(handler().quarry(bench.player)).isSameAs(zombie);
    handler().follow(bench.player);

    assertThat(stacks(apex, zombie)).isZero();
  }

  @Test
  void theRampHoldAgainstAPlayerStillWorksAtThreeSeconds() {
    learn(1);
    ApexPredator apex = bench.upgrade("hunter", ApexPredator.class, 3);
    FakePlayer rival = rival(0.5D, 8.5D);
    bench.kit.hit(bench.player, rival, 3D, false);
    returnAfter(60);

    handler().follow(bench.player);

    assertThat(stacks(apex, rival)).isGreaterThan(0);
  }

  @Test
  void theRampHoldAgainstAPlayerIsHalved() {
    learn(1);
    ApexPredator apex = bench.upgrade("hunter", ApexPredator.class, 3);
    FakePlayer rival = rival(0.5D, 8.5D);
    bench.kit.hit(bench.player, rival, 3D, false);
    returnAfter(61);

    assertThat(handler().quarry(bench.player)).isSameAs(rival);
    handler().follow(bench.player);

    assertThat(stacks(apex, rival)).isZero();
  }

  private void returnAfter(int ticks) {
    // Stay outside follow range but within mark range. Advancing simulated ticks runs follow tasks
    // without expiring their 400 ms wall-clock pulses, which would mask the result on return.
    Loc start = bench.player.location();
    bench.player.teleport(new Loc(bench.world, 0.5D, SignatureBench.Y, 40.5D), TeleportCause.PLUGIN);
    bench.advance(ticks);
    bench.player.teleport(start, TeleportCause.PLUGIN);
  }

  private int stacks(ApexPredator apex, art.arcane.adapt.platform.entity.EntityRef target) {
    return apex.ramps.stacks(bench.player.uuid(), target.uuid(), 0L, System.currentTimeMillis() + 50L);
  }

  private void dashAndHit(AgilityMob zombie) {
    handler().dashed(bench.player);
    bench.kit.hit(bench.player, zombie, 3D, false);
  }

  private void airborne(int charges) {
    bench.player.setOnGround(false);
    sky.charges.put(bench.player.uuid(), charges);
  }

  private Map<String, Double> scalars() {
    Map<String, Double> scalars = new HashMap<>();
    AgilityDash.homingScalars(bench.player, scalars);
    return scalars;
  }

  private FakePlayer rival(double x, double z) {
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, x, SignatureBench.Y, z)));
    rival.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    rival.setHealth(20D);
    bench.platform.host().track(rival);
    return rival;
  }

  private long filledUntil() {
    Long until = (Long) ((Map<?, ?>) CraftingGear.field(AgilityMoves.slipstream(), "filledUntil")).get(bench.player.uuid());
    return until == null ? 0L : until;
  }

  private void clearFill() {
    ((Map<?, ?>) CraftingGear.field(AgilityMoves.slipstream(), "filledUntil")).clear();
  }

  private RunItDown handler() {
    return bench.handler("agility", "hunter", AbilitySlot.FIRST, RunItDown.class);
  }

  private void learn(int level) {
    bench.ability("agility", "hunter", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
    sky = bench.upgrade("agility", Skyrunner.class, 3);
  }
}
