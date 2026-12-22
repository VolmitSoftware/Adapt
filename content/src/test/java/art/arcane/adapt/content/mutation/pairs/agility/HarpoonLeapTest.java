package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class HarpoonLeapTest {
  @TempDir Path data;
  private SignatureBench bench;
  private HarpoonLeap leap;
  private AgilityMob target;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillSeaborne.class));
    bench.ability("agility", "seaborne", AbilitySlot.SECOND, 1);
    bench.upgrade("agility", Skyrunner.class, 1);
    leap = bench.handler("agility", "seaborne", AbilitySlot.SECOND, HarpoonLeap.class);
    target = AgilityMob.at(bench, "drowned", 8.5D, 0.5D);
  }

  @AfterEach
  void close() {
    bench.close();
  }

  @Test
  void aRealSkyrunnerDashRidesTheStrikeInsteadOfTheLookAndRefundsTheCharge() {
    strike();
    int initial = dash();
    assertThat(initial).isPositive();
    assertThat(AgilityMoves.airCharges(bench.player)).isEqualTo(initial);
    assertThat(bench.player.velocity().x()).isCloseTo(1.6D, within(0.001D));
    assertThat(bench.player.velocity().z()).isCloseTo(0D, within(0.001D));
    assertThat(bench.ready(leap)).isFalse();
  }

  @Test
  void landingRepeatsTheActualThrowOnlyWithinTheLevelOneRadius() {
    AgilityMob nearby = AgilityMob.at(bench, "drowned", 8.5D, 2.4D);
    AgilityMob outside = AgilityMob.at(bench, "drowned", 8.5D, 2.6D);
    FakeProjectile trident = strike();
    bench.adapt.post(damage(trident, 6.5D));
    dash();
    assertThat(nearby.health()).isEqualTo(20D);
    arrive();
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(target.health()).isEqualTo(13.5D);
    assertThat(nearby.health()).isEqualTo(13.5D);
    assertThat(outside.health()).isEqualTo(20D);
    assertThat(bench.world.lightningStrikes()).isEmpty();
  }

  @Test
  void aBlockStrikeCanLaunchTheLeapWithoutATarget() {
    FakeProjectile trident = trident();
    bench.adapt.post(new ProjectileHitEvent(trident, null, bench.world.blockAt(9, Y, 0), BlockFace.WEST));
    dash();
    arrive();
    assertThat(target.health()).isEqualTo(12D);
  }

  @Test
  void aMissedWindowLeavesTheDashAndItsCostAlone() {
    strike();
    bench.advance(31);
    assertOrdinaryDash();
  }

  @Test
  void aCancelledImpactDoesNotMarkTheTarget() {
    ProjectileHitEvent event = new ProjectileHitEvent(trident(), target, null, null);
    event.setCancelled(true);
    bench.adapt.post(event);
    assertOrdinaryDash();
  }

  @Test
  void aProtectedDamageEventVoidsThatTridentMark() {
    EntityDamageByEntityEvent event = damage(strike(), 8D);
    event.setCancelled(true);
    bench.adapt.post(event);
    assertOrdinaryDash();
  }

  @Test
  void theSecondTridentCannotRewriteTheFirstTridentsDamage() {
    strike();
    bench.adapt.post(damage(trident(), 17D));
    dash();
    arrive();
    assertThat(target.health()).isEqualTo(12D);
  }

  @Test
  void aClaimRefusesTheLandingBeforeTheRefund() {
    strike();
    LandingClaim claim = new LandingClaim();
    AdaptApi.protection().register(claim);
    try {
      assertOrdinaryDash();
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  @Test
  void aSolidWallBlocksTheLeapAndTheBolt() {
    bench.world.set(3, Y, 0, "stone").set(3, Y + 1, 0, "stone");
    bench.player.setInWater(true);
    strike();
    assertOrdinaryDash();
    bench.advance(45);
    assertThat(target.health()).isEqualTo(20D);
    assertThat(bench.world.lightningStrikes()).isEmpty();
  }

  @Test
  void aLongThrowNeedsTheHigherRank() {
    target.moveTo(new Loc(bench.world, 30.5D, Y, 0.5D));
    strike();
    assertOrdinaryDash();
  }

  @Test
  void levelThreeReachesFortyBlocksAndHasALargerLanding() {
    bench.kit.learn("agility", "seaborne", AbilitySlot.SECOND, 3);
    target.moveTo(new Loc(bench.world, 40.5D, Y, 0.5D));
    AgilityMob nearby = AgilityMob.at(bench, "drowned", 40.5D, 3.4D);
    strike();
    dash();
    arrive();
    assertThat(nearby.health()).isEqualTo(12D);
  }

  @Test
  void wetArrivalCallsTheStormOnceOnTheStruckMob() {
    bench.upgrade("seaborne", Maelstrom.class, 3);
    bench.player.setInWater(true);
    strike();
    dash();
    arrive();
    assertThat(bench.world.lightningStrikes()).hasSize(1);
    assertThat(target.health()).isLessThan(12D);
  }

  @Test
  void movingAwayEvadesTheWetLandingAndTheBolt() {
    bench.upgrade("seaborne", Maelstrom.class, 3);
    bench.player.setInWater(true);
    strike();
    dash();
    Loc at = target.location();
    target.moveTo(at.add(0D, 0D, 7D));
    bench.player.moveTo(at);
    bench.advance(3);
    assertThat(target.health()).isEqualTo(20D);
    assertThat(bench.world.lightningStrikes()).isEmpty();
  }

  @Test
  void changingWorldsStopsTheLaunch() {
    strike();
    dash();
    FakeWorld nether = new FakeWorld("nether");
    bench.player.moveTo(new Loc(nether, 0.5D, Y, 0.5D));
    bench.adapt.post(new PlayerChangedWorldEvent(bench.player, bench.world));
    bench.player.setVelocity(Vec3.ZERO);
    bench.advance(4);
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(target.health()).isEqualTo(20D);
  }

  @Test
  void losingTheAbilityInFlightPreventsLandingDamageAndFurtherPushes() {
    strike();
    dash();
    bench.kit.learn("agility", "seaborne", AbilitySlot.SECOND, 0);
    bench.player.setVelocity(Vec3.ZERO);
    bench.advance(2);
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    arrive();
    assertThat(target.health()).isEqualTo(20D);
  }

  @Test
  void timingOutFarFromTheStrikeDoesNotCreateALandingAtTheLauncher() {
    AgilityMob bystander = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    strike();
    dash();
    bench.advance(45);
    assertThat(bystander.health()).isEqualTo(20D);
  }

  @Test
  void closingThePassageAtHeadHeightStopsAnOngoingLeap() {
    strike();
    dash();
    assertThat(bench.player.velocity().x()).isPositive();
    bench.world.set(1, Y + 1, 0, "stone");
    bench.advance(2);
    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    arrive();
    assertThat(target.health()).isEqualTo(20D);
  }

  @Test
  void aNewClaimStopsAnOngoingLeap() {
    strike();
    dash();
    bench.player.moveTo(new Loc(bench.world, 5.5D, Y, 0.5D));
    LandingClaim claim = new LandingClaim();
    AdaptApi.protection().register(claim);
    try {
      bench.advance(2);
      assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    } finally {
      AdaptApi.protection().unregister(claim);
    }
    arrive();
    assertThat(target.health()).isEqualTo(20D);
  }

  private FakeProjectile trident() {
    FakeProjectile trident = bench.world.add(new FakeProjectile(Id.minecraft("trident"), target.location()));
    trident.setShooter(bench.player);
    return trident;
  }

  private FakeProjectile strike() {
    FakeProjectile trident = trident();
    bench.adapt.post(new ProjectileHitEvent(trident, target, null, null));
    return trident;
  }

  private EntityDamageByEntityEvent damage(FakeProjectile trident, double amount) {
    return new EntityDamageByEntityEvent(target, trident, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("trident"), amount, false, FinalDamage.IDENTITY);
  }

  private int dash() {
    AgilityParents.sprintJump(bench);
    int initial = AgilityMoves.airCharges(bench.player);
    AgilityParents.leftClickAir(bench);
    bench.advance(1);
    return initial;
  }

  private void assertOrdinaryDash() {
    int initial = dash();
    assertThat(AgilityMoves.airCharges(bench.player)).isEqualTo(initial - 1);
    assertThat(bench.player.velocity().z()).isPositive();
    assertThat(bench.ready(leap)).isTrue();
  }

  private void arrive() {
    bench.player.moveTo(target.location());
    bench.advance(3);
  }

  private record LandingClaim() implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return location.x() < 6D;
    }
  }
}
