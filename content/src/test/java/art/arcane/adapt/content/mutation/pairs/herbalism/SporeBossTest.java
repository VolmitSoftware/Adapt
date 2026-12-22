package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Blocking, third ability: Spore Boss stores blocked hits as spores and bursts them on a bash. */
class SporeBossTest {
  private static final Id MOB_ATTACK = Id.minecraft("mob_attack");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id WEAKNESS = Id.minecraft("weakness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;
  private SporeBoss boss;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillBlocking.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("herbalism", "blocking", AbilitySlot.THIRD, level);
    boss = bench.handler("herbalism", "blocking", AbilitySlot.THIRD, SporeBoss.class);
    HerbalismG1Fixtures.parent(bench, "blocking", BlockingBulwarkBash.class, 1);
    bench.player.setBlocking(true);
  }

  private FakeLiving zombie(double x, double z) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
  }

  /** A hit from a zombie in front that the raised shield fully stops. */
  private void block() {
    FakeLiving attacker = zombie(0.5D, 1.5D);
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        MOB_ATTACK, 4D, false, FinalDamage.IDENTITY, (double base) -> base));
  }

  private void charge(int charges) {
    for (int i = 0; i < charges; i++) {
      block();
      clock.advance(1_000L);
    }
  }

  private void bash(FakeLiving target) {
    BashLanded.post(bench.player, target, BashLanded.Source.BULWARK_BASH);
    bench.advance(1);
  }

  @Test
  void blockedHitsStoreAtMostOneChargeASecond() {
    learn(1);

    block();
    block();
    assertThat(boss.charges(bench.player)).isEqualTo(1);

    clock.advance(1_000L);
    block();
    assertThat(boss.charges(bench.player)).isEqualTo(2);
  }

  @Test
  void chargesStopAtTheLevelsMostAndTheTopLevelHoldsFive() {
    learn(1);
    charge(6);
    assertThat(boss.charges(bench.player)).isEqualTo(3);

    bench.kit.learn("herbalism", "blocking", AbilitySlot.THIRD, 3);
    charge(3);
    assertThat(boss.charges(bench.player)).isEqualTo(5);
  }

  @Test
  void chargesFadeTenSecondsAfterTheLastBlock() {
    learn(1);
    charge(2);

    clock.advance(9_000L);
    bench.advance(200);

    assertThat(boss.charges(bench.player)).isZero();
  }

  @Test
  void aBashBurstsACloudThatGrowsWithTheCharges() {
    learn(3);
    charge(4);
    FakeLiving target = zombie(0.5D, 1.5D);
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      bash(target);

      assertThat(cues.named(SporeBoss.CUE)).singleElement()
          .satisfies((HerbalismCueSpy.Sent sent) -> assertThat(sent.args().number("radius", 0D)).isEqualTo(6D));
    }
    assertThat(boss.charges(bench.player)).isZero();
    assertThat(target.effect(POISON).amplifier()).isEqualTo(1);
    assertThat(target.effect(WEAKNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void theFirstLevelPoisonsAtOneAndTheCloudReachesOnlyItsRadius() {
    learn(1);
    charge(1);
    FakeLiving target = zombie(0.5D, 1.5D);
    FakeLiving near = zombie(2.5D, 1.5D);
    FakeLiving far = zombie(5.5D, 1.5D);

    bash(target);

    assertThat(target.effect(POISON).amplifier()).isZero();
    assertThat(near.hasEffect(POISON)).isTrue();
    assertThat(far.hasEffect(POISON)).isFalse();
  }

  @Test
  void hostileMobsLoseTargetsFarFromThePlayer() {
    learn(1);
    charge(2);
    FakeLiving far = zombie(0.5D, 12.5D);
    FakeMob hunter = FakeMob.at(bench.world, Id.minecraft("skeleton"), 1.5D, SignatureBench.Y, 2.5D);
    hunter.trait(EntityTrait.MONSTER);
    hunter.trait(EntityTrait.ENEMY);
    hunter.setTarget(far);
    FakeMob guard = FakeMob.at(bench.world, Id.minecraft("skeleton"), -1.5D, SignatureBench.Y, 2.5D);
    guard.trait(EntityTrait.MONSTER);
    guard.trait(EntityTrait.ENEMY);
    guard.setTarget(bench.player);

    bash(zombie(0.5D, 1.5D));

    assertThat(hunter.target()).isNull();
    assertThat(guard.target()).isSameAs(bench.player);
  }

  @Test
  void playersInTheCloudGetOnlyALightDose() {
    learn(3);
    charge(3);
    FakePlayer rival = bench.platform.player("Rival", 1.5D, SignatureBench.Y, 2.5D);

    bash(zombie(0.5D, 1.5D));

    assertThat(rival.effect(POISON).amplifier()).isZero();
    assertThat(rival.effect(POISON).durationTicks()).isEqualTo(boss.getConfig().playerEffectTicks);
    assertThat(rival.effect(WEAKNESS).amplifier()).isZero();
    assertThat(bench.player.hasEffect(POISON)).isFalse();
  }

  @Test
  void aBigBurstLeavesTheBashedMobUnableToAttackForAMoment() {
    learn(1);
    charge(3);
    FakeLiving target = zombie(0.5D, 1.5D);
    bash(target);

    EntityDamageByEntityEvent swing = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, target, target,
        DamageCause.ENTITY_ATTACK, MOB_ATTACK, 4D, false, FinalDamage.IDENTITY));
    assertThat(swing.isCancelled()).isTrue();

    clock.advance(boss.getConfig().knockdownTicks * 50L);
    EntityDamageByEntityEvent later = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, target, target,
        DamageCause.ENTITY_ATTACK, MOB_ATTACK, 4D, false, FinalDamage.IDENTITY));
    assertThat(later.isCancelled()).isFalse();
  }

  @Test
  void aSmallBurstDoesNotStopTheBashedMob() {
    learn(1);
    charge(2);
    FakeLiving target = zombie(0.5D, 1.5D);
    bash(target);

    EntityDamageByEntityEvent swing = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, target, target,
        DamageCause.ENTITY_ATTACK, MOB_ATTACK, 4D, false, FinalDamage.IDENTITY));

    assertThat(swing.isCancelled()).isFalse();
  }

  @Test
  void aSecondReleaseWaitsOutTheCooldown() {
    learn(1);
    charge(1);
    bash(zombie(0.5D, 1.5D));
    charge(1);

    FakeLiving early = zombie(-0.5D, 1.5D);
    bash(early);
    assertThat(early.hasEffect(POISON)).isFalse();
    assertThat(boss.charges(bench.player)).isEqualTo(1);

    clock.advance(boss.getConfig().releaseCooldownMillis);
    FakeLiving later = zombie(-1.5D, 1.5D);
    bash(later);
    assertThat(later.hasEffect(POISON)).isTrue();
  }

  @Test
  void withoutABashNothingIsStored() {
    bench.ability("herbalism", "blocking", AbilitySlot.THIRD, 3);
    boss = bench.handler("herbalism", "blocking", AbilitySlot.THIRD, SporeBoss.class);
    bench.player.setBlocking(true);
    bulwarkBashOff();

    charge(2);

    assertThat(boss.charges(bench.player)).isZero();
  }

  /** Mutated players keep Bulwark Bash as heritage, so only a server that turns it off leaves them without a bash. */
  private void bulwarkBashOff() {
    for (Adaptation<?> adaptation : bench.registry.getSkill("blocking").getAdaptations()) {
      if (adaptation instanceof BlockingBulwarkBash bash) {
        Object config = bash.getConfig();
        try {
          Field enabled = config.getClass().getField("enabled");
          enabled.setAccessible(true);
          enabled.setBoolean(config, false);
        } catch (ReflectiveOperationException e) {
          throw new AssertionError(e);
        }
      }
    }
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
