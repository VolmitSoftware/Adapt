package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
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

/** Stealth leading Blocking, third ability: Shadow Guard turns the hit that breaks a charged ghost armor into a guard. */
class ShadowGuardTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final double EPS = 1.0E-6D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;
  private UmbralForm umbral;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillBlocking.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("stealth", "blocking", AbilitySlot.THIRD, level);
    assertThat(bench.handler("stealth", "blocking", AbilitySlot.THIRD, ShadowGuard.class)).isNotNull();
    bench.upgrade("blocking", MirrorGuard.class, 3);
    MirrorGuard.raisedAt(bench.player, 0L);
    umbral = PairTests.meld(bench);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.moveTo(bench.player.location().withRotation(-90F, 0F));
  }

  private EntityDamageByEntityEvent hit(LivingRef attacker, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  /** A timed raise takes one hit from the mob in front: a real Mirror Guard negate. */
  private void negate() {
    MirrorGuard.raisedAt(bench.player, System.currentTimeMillis());
    assertThat(hit(PairTests.mob(bench), 4D).isCancelled()).as("a real negate").isTrue();
    bench.advance(3);
  }

  private StealthPairMob behind() {
    return StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, -2.5D);
  }

  @Test
  void aMirrorGuardNegateFillsTheLayerAndShowsItsRim() {
    learn(1);
    List<AdaptEffectEvent> cues = StealthCueLog.cues(bench, "shadow_guard");
    assertThat(umbral.armor(bench.player)).isZero();

    negate();

    assertThat(umbral.armor(bench.player)).isCloseTo(umbral.maxArmor(bench.player), within(EPS));
    assertThat(cues).singleElement().satisfies((AdaptEffectEvent event) -> assertThat(event.args().flag("charge")).isTrue());
  }

  @Test
  void aHitThatBreaksTheChargedLayerIsNegatedAndMirroredBack() {
    learn(1);
    negate();
    StealthPairMob attacker = behind();

    EntityDamageByEntityEvent blow = hit(attacker, 10D);
    bench.advance(3);

    assertThat(blow.isCancelled()).isTrue();
    assertThat(attacker.damageTaken()).isCloseTo(10D * 0.6D, within(EPS));
    assertThat(umbral.armor(bench.player)).isZero();
  }

  @Test
  void theMirroredShareGrowsWithTheLevel() {
    learn(3);
    negate();
    StealthPairMob attacker = behind();

    hit(attacker, 10D);
    bench.advance(3);

    assertThat(attacker.damageTaken()).isCloseTo(10D, within(EPS));
  }

  @Test
  void theAutomaticGuardDoesNotChargeTheLayerAgain() {
    learn(1);
    negate();
    hit(behind(), 10D);
    bench.advance(3);
    clock.advance(10_000L);

    EntityDamageByEntityEvent next = hit(behind(), 10D);

    assertThat(next.isCancelled()).isFalse();
    assertThat(umbral.armor(bench.player)).isZero();
  }

  @Test
  void anUnchargedLayerBreaksAsAnOrdinaryHit() {
    learn(1);
    umbral.addArmor(bench.player, umbral.maxArmor(bench.player));
    StealthPairMob attacker = behind();

    EntityDamageByEntityEvent blow = hit(attacker, 10D);

    assertThat(blow.isCancelled()).isFalse();
    assertThat(umbral.armor(bench.player)).isZero();
    bench.advance(3);
    assertThat(attacker.damageTaken()).isZero();
  }

  @Test
  void anotherGuardWithinFourSecondsIsAnOrdinaryHit() throws InterruptedException {
    learn(1);
    negate();
    assertThat(hit(behind(), 10D).isCancelled()).isTrue();
    // The level-three parent uses a 1.5s real cooldown. Shadow Guard reads the injected clock.
    Thread.sleep(1_600L);
    clock.advance(1_600L);
    negate();

    EntityDamageByEntityEvent early = hit(behind(), 10D);

    assertThat(early.isCancelled()).as("under four seconds after the last automatic guard").isFalse();
    Thread.sleep(1_600L);
    clock.advance(2_400L);
    negate();
    assertThat(hit(behind(), 10D).isCancelled()).as("after four seconds").isTrue();
  }

  @Test
  void aHitSomeoneElseAlreadyCancelledDoesNotSpendTheCharge() {
    learn(1);
    negate();
    StealthPairMob attacker = behind();
    EntityDamageByEntityEvent saved = new EntityDamageByEntityEvent(bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY);
    saved.setCancelled(true);

    bench.adapt.post(saved);
    bench.advance(3);

    assertThat(attacker.damageTaken()).isZero();
    assertThat(umbral.armor(bench.player)).isCloseTo(umbral.maxArmor(bench.player), within(EPS));
    assertThat(hit(behind(), 10D).isCancelled()).as("the charge is still there").isTrue();
  }

  @Test
  void levelTwoSlowsTheAttackerAndLevelOneDoesNot() {
    learn(2);
    negate();
    StealthPairMob attacker = behind();

    hit(attacker, 10D);
    bench.advance(3);

    EffectInstance slow = attacker.effect(SLOWNESS);
    assertThat(slow).isNotNull();
    assertThat(slow.durationTicks()).isEqualTo(20);
    assertThat(slow.amplifier()).isEqualTo(1);
  }

  @Test
  void levelOneLeavesTheAttackerUnslowedAndTheVeilDown() {
    learn(1);
    negate();
    StealthPairMob attacker = behind();
    attacker.setTarget(bench.player);

    hit(attacker, 10D);
    bench.advance(3);

    assertThat(attacker.effect(SLOWNESS)).isNull();
    assertThat(attacker.target()).isNotNull();
  }

  @Test
  void levelThreeHidesYouAgainAndTheAttackerLosesYou() {
    learn(3);
    negate();
    StealthPairMob attacker = behind();
    attacker.setTarget(bench.player);

    hit(attacker, 10D);
    bench.advance(3);

    assertThat(PairTests.veiled(bench)).isTrue();
    assertThat(attacker.target()).isNull();
  }

  @Test
  void aPlayerAttackerTakesNoMoreThanFourHearts() {
    learn(3);
    negate();
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, -2.5D);

    hit(rival, 20D);
    bench.advance(3);

    assertThat(rival.damageTaken()).isCloseTo(8D, within(EPS));
  }

  @Test
  void theGuardShowsItsPaneOnTheAttackersSide() {
    learn(1);
    negate();
    List<AdaptEffectEvent> cues = StealthCueLog.cues(bench, "shadow_guard");

    hit(behind(), 10D);

    assertThat(cues).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.args().flag("charge")).isFalse();
      assertThat(event.args().vector("dir", Vec3.ZERO).z()).isPositive();
    });
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
