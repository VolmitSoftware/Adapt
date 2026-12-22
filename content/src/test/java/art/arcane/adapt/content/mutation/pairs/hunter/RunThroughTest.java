package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.kinetics.KineticsLanceSpeed;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Kinetics, third ability: Run Through carries a fast killing spear hit on to the next creature. */
class RunThroughTest {
  private static final Id SPEED_SOURCE = Id.adapt("test/run_through");
  private static final double FAST = 0.4D;

  @TempDir
  Path data;

  private HunterBench hunter;
  private HunterMob first;
  private List<AdaptEffectEvent> cues;
  private double speed = FAST;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "kinetics", SkillKinetics.class);
    hunter.mutateOnly();
    Lancer lancer = hunter.bench.upgrade("kinetics", Lancer.class, 1);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    FakeItem spear = FakeItem.of("iron_spear");
    hunter.bench.player.holding(lancer.isLance(spear) ? spear : FakeItem.of("trident"));
    KineticsLanceSpeed.speedSource(SPEED_SOURCE, (art.arcane.adapt.platform.entity.PlayerRef player) -> speed);
    first = hunter.zombie(0.5D, 2.5D);
    cues = hunter.cues(HunterPairCues.RUN_THROUGH);
  }

  @AfterEach
  void stop() {
    KineticsLanceSpeed.speedSource(SPEED_SOURCE, (art.arcane.adapt.platform.entity.PlayerRef player) -> 0D);
    hunter.close();
  }

  private EntityDamageByEntityEvent charge(HunterMob target, double damage) {
    Loc from = hunter.bench.player.location();
    hunter.bench.adapt.post(new PlayerMoveEvent(hunter.bench.player, from, from.add(0D, 0D, speed)));
    EntityDamageByEntityEvent hit = hunter.hit(target, damage);
    hunter.bench.advance(2);
    return hit;
  }

  private HunterMob behind(double z) {
    return hunter.zombie(0.5D, z);
  }

  @Test
  void aFastHitThatLeavesTheTargetUnderHalfSkewersTheNextOneAtLevelOne() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    HunterMob second = behind(4.5D);

    EntityDamageByEntityEvent hit = charge(first, 12D);

    assertThat(second.damageTaken()).isCloseTo(hit.finalDamage() * 0.6D, within(1.0E-6D));
    assertThat(cues).hasSize(1);
  }

  @Test
  void aKillingHitAlsoSkewers() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    HunterMob second = behind(4.5D);
    first.setHealth(3D);

    charge(first, 6D);

    assertThat(second.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void theSkewerKeepsTheRunGoing() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    behind(4.5D);

    charge(first, 12D);

    assertThat(hunter.bench.player.velocity().z()).isGreaterThan(0.3D);
  }

  @Test
  void theTopLevelHitsTheNextCreatureForTheFullShare() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    HunterMob second = behind(4.5D);

    EntityDamageByEntityEvent hit = charge(first, 12D);

    assertThat(second.damageTaken()).isCloseTo(hit.finalDamage(), within(1.0E-6D));
  }

  @Test
  void levelOneDoesNotReachFiveBlocksPastTheTarget() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    HunterMob far = behind(7.5D);

    charge(first, 12D);

    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void theTopLevelReachesFiveBlocksPastTheTarget() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    HunterMob far = behind(7.5D);

    charge(first, 12D);

    assertThat(far.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void aSlowHitStaysPlain() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    HunterMob second = behind(4.5D);
    speed = 0.2D;

    charge(first, 12D);

    assertThat(second.damageTaken()).isZero();
    assertThat(cues).isEmpty();
  }

  @Test
  void aHitThatLeavesTheTargetHealthyStaysPlain() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    HunterMob second = behind(4.5D);

    charge(first, 4D);

    assertThat(second.damageTaken()).isZero();
  }

  @Test
  void aSecondChargeInsideTheCooldownDoesNotSkewer() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    behind(4.5D);
    HunterMob nextFirst = behind(8.5D);
    HunterMob nextSecond = behind(10.5D);
    charge(first, 12D);

    charge(nextFirst, 12D);

    assertThat(nextSecond.damageTaken()).isZero();
    assertThat(cues).hasSize(1);
  }

  @Test
  void nothingInLineSpendsNoCooldown() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    charge(first, 12D);
    assertThat(cues).isEmpty();
    HunterMob second = behind(4.5D);

    charge(first, 12D);

    assertThat(second.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void aRaisedShieldFacingTheChargeStopsTheSkewer() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 0.5D,
        SignatureBench.Y, 4.5D, 180F, 0F)));
    rival.holding(FakeItem.of("shield"));
    rival.setBlocking(true);

    charge(first, 12D);

    assertThat(rival.damageTaken()).isZero();
  }
}
