package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Kinetics, second ability: Primed Smash turns a parry into a mace smash without a fall. */
class PrimedSmashTest {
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
  void aParryThenAMaceHitLandsAFourBlockSmashAtLevelOne() {
    learn(1);
    FakeLiving vindicator = primed(mace(), 1);

    EntityDamageByEntityEvent hit = swing(vindicator);

    assertThat(hit.damage()).isCloseTo(SWING + 14D, within(1.0E-6D));
    assertThat(shield.bench.player.fallDistance()).isZero();
    assertThat(shield.bench.player.damageTaken()).isZero();
  }

  @Test
  void higherLevelsSmashFromHigher() {
    learn(2);
    assertThat(swing(primed(mace(), 2)).damage()).isCloseTo(SWING + 18D, within(1.0E-6D));
    shield.close();
    start();
    learn(3);
    assertThat(swing(primed(mace(), 3)).damage()).isCloseTo(SWING + 22D, within(1.0E-6D));
  }

  @Test
  void theWindowClosesAfterOneAndAHalfSeconds() {
    learn(1);
    FakeLiving vindicator = primed(mace(), 1);

    clock.advance(1_600L);

    assertThat(swing(vindicator).damage()).isCloseTo(SWING, within(1.0E-6D));
  }

  @Test
  void densityAddsItsPerBlockBonus() {
    learn(1);
    FakeItem mace = mace();
    mace.enchant("density", 2);

    assertThat(swing(primed(mace, 1)).damage()).isCloseTo(SWING + MaceSmash.bonus(4D, 2), within(1.0E-6D));
    assertThat(MaceSmash.bonus(4D, 2)).isGreaterThan(14D);
  }

  @Test
  void windBurstLaunchesTheBearer() {
    learn(1);
    FakeItem mace = mace();
    mace.enchant("wind_burst", 1);

    swing(primed(mace, 1));

    assertThat(shield.bench.player.velocity().y()).isGreaterThan(1D);
  }

  @Test
  void aPlayerTakesATwoBlockSmash() {
    learn(3);
    mace();
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    shield.parry(rival);
    shield.bench.player.setBlocking(false);

    assertThat(swing(rival).damage()).isCloseTo(SWING + 8D, within(1.0E-6D));
  }

  @Test
  void theSmashReleasesAndEmptiesRecoilsStore() {
    learn(1);
    shield.bench.kit.learn("blocking", "kinetics", AbilitySlot.FIRST, 1);
    Recoil recoil = shield.bench.handler("blocking", "kinetics", AbilitySlot.FIRST, Recoil.class);
    FakeLiving vindicator = primed(mace(), 1);
    double held = recoil.stored(shield.bench.player);

    EntityDamageByEntityEvent hit = swing(vindicator);

    assertThat(held).isGreaterThan(0D);
    assertThat(hit.damage()).isCloseTo(SWING + 14D + held * 0.6D, within(1.0E-6D));
    assertThat(recoil.stored(shield.bench.player)).isZero();
  }

  @Test
  void theCooldownStopsASecondPrime() {
    PrimedSmash smash = learn(1);
    FakeLiving vindicator = primed(mace(), 1);
    swing(vindicator);

    shield.parry(vindicator);
    shield.bench.player.setBlocking(false);

    assertThat(smash.primed(shield.bench.player)).isFalse();
    assertThat(swing(vindicator).damage()).isCloseTo(SWING, within(1.0E-6D));
  }

  @Test
  void aParryWithoutAMaceDoesNotPrime() {
    PrimedSmash smash = learn(1);
    shield.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250));

    shield.parry(shield.zombie(0.5D, 2.5D));

    assertThat(smash.primed(shield.bench.player)).isFalse();
  }

  private PrimedSmash learn(int level) {
    return shield.ability(AbilitySlot.SECOND, level, PrimedSmash.class);
  }

  private FakeItem mace() {
    FakeItem mace = FakeItem.tool("mace", 500);
    shield.bench.player.inventory().setMainHand(mace);
    return mace;
  }

  /** Parries a zombie with {@code mace} in hand, lowers the shield and returns the zombie. */
  private FakeLiving primed(FakeItem mace, int level) {
    shield.bench.player.inventory().setMainHand(mace);
    FakeLiving vindicator = shield.zombie(0.5D, 2.5D);
    shield.parry(vindicator);
    shield.bench.player.setBlocking(false);
    assertThat(shield.bench.handler("blocking", "kinetics", AbilitySlot.SECOND, PrimedSmash.class)
        .primed(shield.bench.player)).as("primed at level %d", level).isTrue();
    return vindicator;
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
