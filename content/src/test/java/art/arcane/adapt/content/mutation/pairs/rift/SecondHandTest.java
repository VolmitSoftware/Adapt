package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Chronos, third ability: Second Hand leaves a shade at the blink's start that repeats your melee blows. */
class SecondHandTest {
  private static final double HIT = 10D;
  private static final double FAR_X = RiftArrivalMoves.FAR_X;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving pack;
  private FakeLiving archer;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillChronos.class));
    RiftArrivalMoves.floor(bench);
    pack = RiftArrivalMoves.zombie(bench, 2.5D);
    archer = RiftArrivalMoves.zombie(bench, FAR_X + 2D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void blowsLandedAfterABlinkOutOfAMeleeAreRepeatedOnThePackAtLevelOne() {
    learn(1);

    meleeThenBlink();
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(pack.damageTaken()).isEqualTo(HIT * 0.45D);
  }

  @Test
  void theEchoShareGrowsWithTheLevel() {
    learn(3);

    meleeThenBlink();
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(pack.damageTaken()).isEqualTo(HIT * 0.75D);
  }

  @Test
  void theEchoWaitsFiveTicks() {
    learn(1);
    meleeThenBlink();

    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(2);
    assertThat(pack.damageTaken()).isZero();

    bench.advance(8);
    assertThat(pack.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void everyBlowInTheShadesLifeIsRepeated() {
    learn(1);
    meleeThenBlink();

    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(pack.damageTaken()).isEqualTo(2D * HIT * 0.45D);
  }

  @Test
  void onlyTheNearestHostileWithinThreeBlocksOfTheShadeTakesIt() {
    learn(1);
    FakeLiving second = RiftArrivalMoves.zombie(bench, 3.4D);
    FakeLiving outside = RiftArrivalMoves.zombie(bench, 4.6D);

    meleeThenBlink();
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(pack.damageTaken()).isGreaterThan(0D);
    assertThat(second.damageTaken()).isZero();
    assertThat(outside.damageTaken()).isZero();
  }

  @Test
  void nothingStandingBesideTheShadeMeansNoEcho() {
    learn(1);
    pack.moveTo(new Loc(bench.world, 5.5D, SignatureBench.Y, 0.5D));

    meleeThenBlink();
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(pack.damageTaken()).isZero();
  }

  @Test
  void anEchoNeverEchoesAndNeverStartsAShade() {
    learn(1);
    meleeThenBlink();

    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(60);

    assertThat(pack.damageTaken()).as("one repeat of one blow").isEqualTo(HIT * 0.45D);
  }

  @Test
  void theShadeFadesAfterItsLife() {
    learn(1);
    meleeThenBlink();

    bench.advance(70);
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(pack.damageTaken()).isZero();
  }

  @Test
  void aBlinkWithoutARecentMeleeLeavesNoShade() {
    learn(1);

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(pack.damageTaken()).isZero();
  }

  @Test
  void aMeleeHitOlderThanFourSecondsDoesNotCount() {
    learn(1);

    bench.kit.hit(bench.player, pack, HIT, false);
    bench.advance(90);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(pack.damageTaken()).isZero();
  }

  @Test
  void aBowShotDoesNotCountAsTheMeleeHit() {
    learn(1);

    bench.adapt.post(new EntityDamageByEntityEvent(pack, bench.player, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), HIT, false, FinalDamage.IDENTITY));
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(pack.damageTaken()).isZero();
  }

  @Test
  void aPearlLandingLeavesNoShade() {
    learn(1);

    bench.kit.hit(bench.player, pack, HIT, false);
    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(pack.damageTaken()).isZero();
  }

  @Test
  void theCooldownHoldsAndShrinksWithTheLevel() {
    SecondHand hand = learn(1);

    meleeThenBlink();

    assertThat(bench.ready(hand)).isFalse();
    assertThat(hand.cooldownMillis(1)).isEqualTo(8_000L);
    assertThat(hand.cooldownMillis(2)).isEqualTo(7_000L);
    assertThat(hand.cooldownMillis(3)).isEqualTo(6_000L);
  }

  @Test
  void passiveAnimalsBesideTheShadeAreLeftAlone() {
    learn(1);
    pack.moveTo(new Loc(bench.world, 40D, SignatureBench.Y, 40D));
    FakeLiving cow = new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D));
    cow.trait(EntityTrait.ANIMAL);
    bench.world.add(cow);

    meleeThenBlink();
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(cow.damageTaken()).isZero();
  }

  @Test
  void aPlayerBesideTheShadeTakesFortyFivePercentWherePvpIsAllowed() {
    learn(3);
    pack.moveTo(new Loc(bench.world, 40D, SignatureBench.Y, 40D));
    FakePlayer foe = bench.platform.player("Foe", 2.5D, SignatureBench.Y, 0.5D);

    meleeThenBlink();
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(foe.damageTaken()).isEqualTo(HIT * 0.45D);
  }

  @Test
  void aPlayerWhereFightsAreRefusedTakesNothing() {
    learn(1);
    pack.moveTo(new Loc(bench.world, 40D, SignatureBench.Y, 40D));
    FakePlayer foe = bench.platform.player("Foe", 2.5D, SignatureBench.Y, 0.5D);

    try (ClaimPast ignored = ClaimPast.open(-5D, ProtectionCheck.PVP)) {
      meleeThenBlink();
      bench.kit.hit(bench.player, archer, HIT, false);
      bench.advance(10);
    }

    assertThat(foe.damageTaken()).isZero();
  }

  @Test
  void aPlayerWithoutTheMutationLeavesNoShade() {
    bench.kit.mutate("rift", "chronos");

    meleeThenBlink();
    bench.kit.hit(bench.player, archer, HIT, false);
    bench.advance(10);

    assertThat(pack.damageTaken()).isZero();
  }

  /** Lands a melee hit on the pack, then blinks away from it. */
  private void meleeThenBlink() {
    bench.kit.hit(bench.player, pack, HIT, false);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
  }

  private SecondHand learn(int level) {
    bench.ability("rift", "chronos", AbilitySlot.THIRD, level);
    SecondHand hand = bench.handler("rift", "chronos", AbilitySlot.THIRD, SecondHand.class);
    assertThat(hand).isNotNull();
    return hand;
  }
}
