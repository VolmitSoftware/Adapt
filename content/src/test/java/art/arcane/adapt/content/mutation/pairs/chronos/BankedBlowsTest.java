package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.ShieldDisableEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Blocking, first ability: Banked Blows stores stopped hits and releases them on a return or a bash. */
class BankedBlowsTest {
  private static final Id MOB_ATTACK = Id.minecraft("mob_attack");
  private static final double EPS = 1.0E-6D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;
  private BankedBlows blows;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillBlocking.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("chronos", "blocking", AbilitySlot.FIRST, level);
    blows = bench.handler("chronos", "blocking", AbilitySlot.FIRST, BankedBlows.class);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setBlocking(true);
  }

  /** A fully blocked hit; returns the damage the engine left on it, which is what the shield stopped. */
  private double stop(FakeLiving attacker, DamageCause cause, double damage) {
    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, cause,
        MOB_ATTACK, damage, false, FinalDamage.IDENTITY, (double base) -> base));
    return hit.damage();
  }

  private FakeLiving zombie(double z) {
    return MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
  }

  @Test
  void blockedMobHitsBankHalfAtTheFirstLevel() {
    learn(1);

    double stopped = stop(zombie(2.5D), DamageCause.ENTITY_ATTACK, 6D);

    assertThat(stopped).isGreaterThan(0D);
    assertThat(blows.held(bench.player)).isCloseTo(stopped * 0.5D, within(EPS));
  }

  @Test
  void theTopLevelBanksAllOfItAndCapsAtThirty() {
    learn(3);

    stop(zombie(2.5D), DamageCause.ENTITY_ATTACK, 20D);
    stop(zombie(3.5D), DamageCause.ENTITY_ATTACK, 20D);
    stop(zombie(4.5D), DamageCause.ENTITY_ATTACK, 20D);

    assertThat(blows.held(bench.player)).isCloseTo(30D, within(EPS));
  }

  @Test
  void theFirstLevelCapsAtTwelve() {
    learn(1);

    for (int index = 0; index < 4; index++) {
      stop(zombie(2.5D + index), DamageCause.ENTITY_ATTACK, 20D);
    }

    assertThat(blows.held(bench.player)).isCloseTo(12D, within(EPS));
  }

  @Test
  void anUnraisedShieldBanksNothing() {
    learn(3);
    bench.player.setBlocking(false);

    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie(2.5D), zombie(3.5D), DamageCause.ENTITY_ATTACK,
        MOB_ATTACK, 6D, false, FinalDamage.IDENTITY));

    assertThat(blows.held(bench.player)).isZero();
  }

  @Test
  void alliedPlayerHitsDoNotBank() {
    learn(3);
    FakePlayer mate = bench.platform.player("Mate", 0.5D, SignatureBench.Y, 2.5D);
    bench.player.addTeammate(mate);

    stop(mate, DamageCause.ENTITY_ATTACK, 6D);

    assertThat(blows.held(bench.player)).isZero();
  }

  @Test
  void aRivalPlayersHitsBank() {
    learn(3);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    double stopped = stop(rival, DamageCause.ENTITY_ATTACK, 6D);

    assertThat(blows.held(bench.player)).isCloseTo(stopped, within(EPS));
  }

  @Test
  void farmedMobHitsDoNotBank() {
    learn(3);
    FakeLiving farmed = zombie(2.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    stop(farmed, DamageCause.ENTITY_ATTACK, 6D);

    assertThat(blows.held(bench.player)).isZero();
  }

  @Test
  void explosionBanksAtMostSix() {
    learn(3);

    stop(zombie(2.5D), DamageCause.ENTITY_EXPLOSION, 40D);

    assertThat(blows.held(bench.player)).isCloseTo(6D, within(EPS));
  }

  @Test
  void aTemperedAegisBashDealsTheBankAsOrdinaryMeleeDamage() {
    learn(3);
    double bank = stop(zombie(2.5D), DamageCause.ENTITY_ATTACK, 10D);
    FakeLiving target = zombie(1.5D);
    double before = target.health();

    BashLanded.post(bench.player, target, BashLanded.Source.TEMPERED_AEGIS);

    assertThat(before - target.health()).isCloseTo(bank, within(EPS));
    assertThat(target.lastDamageType()).isNull();
    assertThat(blows.held(bench.player)).isZero();
  }

  @Test
  void aBulwarkBashLeavesTheBank() {
    learn(3);
    double bank = stop(zombie(2.5D), DamageCause.ENTITY_ATTACK, 10D);
    FakeLiving target = zombie(1.5D);

    BashLanded.post(bench.player, target, BashLanded.Source.BULWARK_BASH);

    assertThat(target.damageTaken()).isZero();
    assertThat(blows.held(bench.player)).isCloseTo(bank, within(EPS));
  }

  @Test
  void aBashFarFromTheTargetKeepsTheBank() {
    learn(3);
    double bank = stop(zombie(2.5D), DamageCause.ENTITY_ATTACK, 10D);
    FakeLiving far = zombie(9.5D);

    BashLanded.post(bench.player, far, BashLanded.Source.TEMPERED_AEGIS);

    assertThat(far.damageTaken()).isZero();
    assertThat(blows.held(bench.player)).isCloseTo(bank, within(EPS));
  }

  @Test
  void releaseOnAPlayerAddsAtMostEight() {
    learn(3);
    stop(zombie(2.5D), DamageCause.ENTITY_ATTACK, 25D);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 1.5D);

    BashLanded.post(bench.player, rival, BashLanded.Source.TEMPERED_AEGIS);

    assertThat(rival.damageTaken()).isCloseTo(8D, within(EPS));
    assertThat(blows.held(bench.player)).isZero();
  }

  @Test
  void aMirrorGuardReturnCarriesTheWholeBank() {
    learn(3);
    MirrorGuard guard = bench.upgrade("blocking", MirrorGuard.class, 1);
    double bank = stop(zombie(2.5D), DamageCause.ENTITY_ATTACK, 10D);
    FakeLiving attacker = zombie(1.5D);
    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, MOB_ATTACK, 4D, false, FinalDamage.IDENTITY);

    guard.reflect(bench.player, hit, 0.5D);
    bench.advance(3);

    assertThat(attacker.damageTaken()).isCloseTo(4D * 0.5D + bank, within(EPS));
    assertThat(blows.held(bench.player)).isZero();
  }

  @Test
  void aReturnWithAnEmptyBankIsPlainMirrorGuard() {
    learn(3);
    MirrorGuard guard = bench.upgrade("blocking", MirrorGuard.class, 1);
    FakeLiving attacker = zombie(1.5D);
    EntityDamageByEntityEvent hit = new EntityDamageByEntityEvent(bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, MOB_ATTACK, 4D, false, FinalDamage.IDENTITY);

    guard.reflect(bench.player, hit, 0.5D);
    bench.advance(3);

    assertThat(attacker.damageTaken()).isCloseTo(2D, within(EPS));
  }

  @Test
  void axeDisableEmptiesTheBank() {
    learn(3);
    stop(zombie(2.5D), DamageCause.ENTITY_ATTACK, 10D);

    bench.adapt.post(new ShieldDisableEvent(bench.player, bench.player.inventory().offHand(), zombie(3.5D), 100));

    assertThat(blows.held(bench.player)).isZero();
  }

  @Test
  void bankFadesAfterFiveSeconds() {
    learn(3);
    double bank = stop(zombie(2.5D), DamageCause.ENTITY_ATTACK, 10D);

    clock.advance(5_000L);
    assertThat(blows.held(bench.player)).isCloseTo(bank, within(EPS));

    clock.advance(1_000L);
    assertThat(blows.held(bench.player)).isCloseTo(bank * 0.8D, within(EPS));

    clock.advance(4_000L);
    assertThat(blows.held(bench.player)).isZero();
  }

  @Test
  void aReleaseWithoutTheMutationIsPlainBash() {
    FakeLiving target = zombie(1.5D);

    BashLanded.post(bench.player, target, BashLanded.Source.TEMPERED_AEGIS);

    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void theReleaseCueNamesTheBrassRingAndTheBlockCueTheFill() {
    learn(3);
    List<AdaptEffectEvent> cues = new ArrayList<>();
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && BankedBlows.CUE.equals(event.cue())) {
        cues.add(event);
      }
    });

    stop(zombie(2.5D), DamageCause.ENTITY_ATTACK, 30D);
    stop(zombie(3.5D), DamageCause.ENTITY_ATTACK, 30D);
    BashLanded.post(bench.player, zombie(1.5D), BashLanded.Source.TEMPERED_AEGIS);

    assertThat(cues).hasSize(3);
    assertThat(cues.get(0).args().flag("release")).isFalse();
    assertThat(cues.get(1).args().number("fill", 0D)).isEqualTo(1D);
    assertThat(cues.get(2).args().flag("release")).isTrue();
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
