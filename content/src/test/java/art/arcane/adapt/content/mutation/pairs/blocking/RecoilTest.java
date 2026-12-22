package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Kinetics, first ability: Recoil stores blocked force and a mace or spear hit releases it. */
class RecoilTest {
  private static final double SWING = 6D;

  @TempDir
  Path data;

  private ShieldBench shield;
  private Clock clock;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "kinetics", SkillKinetics.class);
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(shield.bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void eachBlockStoresItsDamageUpToTheCap() {
    Recoil recoil = learn(1);
    FakeLiving husk = shield.zombie(0.5D, 2.5D);

    shield.blocked(husk, 8D);
    assertThat(recoil.stored(shield.bench.player)).isCloseTo(8D, within(1.0E-6D));
    shield.blocked(husk, 8D);
    shield.blocked(husk, 8D);

    assertThat(recoil.stored(shield.bench.player)).isCloseTo(20D, within(1.0E-6D));
  }

  @Test
  void aMaceHitReleasesTheStoreAsDamageAndEmptiesIt() {
    Recoil recoil = learn(1);
    FakeLiving husk = shield.zombie(0.5D, 2.5D);
    store(husk, 3);
    mace();

    EntityDamageByEntityEvent hit = swing(husk);
    shield.bench.advance(2);

    assertThat(hit.damage()).isCloseTo(SWING + 20D * 0.6D, within(1.0E-6D));
    assertThat(recoil.stored(shield.bench.player)).isZero();
    assertThat(swing(husk).damage()).isCloseTo(SWING, within(1.0E-6D));
  }

  @Test
  void theTopLevelStoresMoreAndReleasesItAll() {
    learn(3);
    FakeLiving husk = shield.zombie(0.5D, 2.5D);
    store(husk, 3);
    mace();

    assertThat(swing(husk).damage()).isCloseTo(SWING + 24D, within(1.0E-6D));
  }

  @Test
  void theStoreLapsesFourSecondsAfterTheLastBlock() {
    Recoil recoil = learn(1);
    FakeLiving husk = shield.zombie(0.5D, 2.5D);
    store(husk, 1);
    mace();

    clock.advance(4_100L);

    assertThat(recoil.stored(shield.bench.player)).isZero();
    assertThat(swing(husk).damage()).isCloseTo(SWING, within(1.0E-6D));
  }

  @Test
  void aSwordHitLeavesTheStoreInPlace() {
    Recoil recoil = learn(1);
    FakeLiving husk = shield.zombie(0.5D, 2.5D);
    store(husk, 1);
    shield.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250));

    assertThat(swing(husk).damage()).isCloseTo(SWING, within(1.0E-6D));
    assertThat(recoil.stored(shield.bench.player)).isCloseTo(8D, within(1.0E-6D));
  }

  @Test
  void farmedAttackersStoreNothing() {
    Recoil recoil = learn(1);
    FakeLiving farmed = shield.zombie(0.5D, 2.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    shield.blocked(farmed, 8D);

    assertThat(recoil.stored(shield.bench.player)).isZero();
  }

  @Test
  void aPlayerTakesHalfOfAtMostTwelveStored() {
    learn(1);
    FakeLiving husk = shield.zombie(0.5D, 2.5D);
    store(husk, 3);
    mace();
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    assertThat(swing(rival).damage()).isCloseTo(SWING + 12D * 0.6D * 0.5D, within(1.0E-6D));
  }

  private Recoil learn(int level) {
    return shield.ability(AbilitySlot.FIRST, level, Recoil.class);
  }

  private void store(FakeLiving attacker, int blocks) {
    for (int i = 0; i < blocks; i++) {
      shield.blocked(attacker, 8D);
    }
    shield.bench.player.setBlocking(false);
  }

  private void mace() {
    shield.bench.player.inventory().setMainHand(FakeItem.tool("mace", 500));
  }

  private EntityDamageByEntityEvent swing(LivingRef target) {
    FakePlayer p = shield.bench.player;
    return BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(target, p, p,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), SWING, false, FinalDamage.IDENTITY));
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
