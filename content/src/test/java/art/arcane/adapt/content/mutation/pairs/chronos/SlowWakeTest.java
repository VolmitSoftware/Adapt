package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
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

/** Chronos leading Agility, third ability: Slow Wake holds Slipstream's speed and freezes the mobs it ran past. */
class SlowWakeTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Slipstream stream;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAgility.class));
    bench.kit.mutate("chronos", "agility");
    stream = bench.upgrade("agility", Slipstream.class, 3);
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void stoppingHoldsTheSlipstreamBonus() {
    learn(1);
    double built = topSpeed();

    stopSprinting();
    move();

    assertThat(built).isGreaterThanOrEqualTo(0.4D);
    assertThat(stream.bonus(bench.player)).isEqualTo(built);
  }

  @Test
  void withoutTheAbilityTheStopResetsSlipstream() {
    topSpeed();

    stopSprinting();

    assertThat(stream.bonus(bench.player)).isZero();
  }

  @Test
  void sprintingAgainInsideTheHoldKeepsTheSpeed() {
    learn(1);
    double built = topSpeed();
    stopSprinting();
    move();

    bench.player.setSprinting(true);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, true));
    move();

    assertThat(stream.bonus(bench.player)).isGreaterThanOrEqualTo(built);
  }

  @Test
  void theHoldEndsAfterItsTime() {
    learn(1);
    slow().getConfig().holdMillisByLevel = new long[]{1L, 1L, 1L};
    topSpeed();
    stopSprinting();
    long end = System.currentTimeMillis() + 5L;
    while (System.currentTimeMillis() <= end) {
      Thread.onSpinWait();
    }

    move();

    assertThat(stream.bonus(bench.player)).isZero();
  }

  @Test
  void aShortRunIsNotHeld() {
    learn(1);
    bench.player.setSprinting(true);

    stopSprinting();

    assertThat(stream.bonus(bench.player)).isZero();
  }

  @Test
  void passedMobsAreMarkedOnce() {
    learn(1);
    FakeLiving zombie = zombie(2D);
    topSpeed();

    move();
    boolean slowed = zombie.hasEffect(SLOWNESS);
    EffectInstance first = zombie.effect(SLOWNESS);
    zombie.removeEffect(SLOWNESS);
    clock.advance(1_000L);
    move();

    assertThat(slowed).isTrue();
    assertThat(first.amplifier()).isEqualTo(1);
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void firstHitOnAMarkedMobFreezesAndAddsBonus() {
    learn(1);
    FakeLiving zombie = zombie(2D);
    double built = topSpeed();
    move();
    stopSprinting();

    double marked = bench.kit.hit(bench.player, zombie, 10D, false).damage();
    int amplifier = zombie.effect(SLOWNESS).amplifier();
    double second = bench.kit.hit(bench.player, zombie, 10D, false).damage();

    assertThat(marked).isGreaterThan(10D).isLessThanOrEqualTo(13D);
    assertThat(marked).isEqualTo(10D * (1D + Math.min(built / 2D, 0.3D)));
    assertThat(amplifier).isGreaterThan(1);
    assertThat(second).isEqualTo(10D);
  }

  @Test
  void aHigherLevelReachesFarther() {
    learn(1);
    FakeLiving far = zombie(4.5D);
    topSpeed();
    move();
    boolean markedAtOne = far.hasEffect(SLOWNESS);
    bench.kit.learn("chronos", "agility", AbilitySlot.THIRD, 3);
    clock.advance(1_000L);

    move();

    assertThat(markedAtOne).isFalse();
    assertThat(far.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void playersAreNeverMarkedOrSlowed() {
    learn(3);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, SignatureBench.Y, 2.5D)));
    rival.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    rival.setHealth(20D);
    bench.platform.host().track(rival);
    topSpeed();

    move();
    double damage = bench.kit.hit(bench.player, rival, 10D, false).damage();

    assertThat(rival.hasEffect(SLOWNESS)).isFalse();
    assertThat(damage).isEqualTo(10D);
  }

  @Test
  void petsAndProtectedMobsAreSkipped() {
    learn(3);
    FakeLiving wolf = mob("wolf", 2D, EntityTrait.ANIMAL, EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    FakeLiving villager = mob("villager", 2.5D, EntityTrait.VILLAGER);
    topSpeed();

    move();

    assertThat(wolf.hasEffect(SLOWNESS)).isFalse();
    assertThat(villager.hasEffect(SLOWNESS)).isFalse();
  }

  private SlowWake slow() {
    return bench.handler("chronos", "agility", AbilitySlot.THIRD, SlowWake.class);
  }

  private void learn(int level) {
    bench.kit.learn("chronos", "agility", AbilitySlot.THIRD, level);
  }

  private FakeLiving zombie(double z) {
    return mob("zombie", z, EntityTrait.MONSTER, EntityTrait.ENEMY, EntityTrait.UNDEAD, EntityTrait.ZOMBIE);
  }

  private FakeLiving mob(String type, double z, EntityTrait... traits) {
    FakeLiving living = bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D + z)));
    for (EntityTrait trait : traits) {
      living.trait(trait);
    }
    living.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    living.setHealth(20D);
    bench.platform.host().track(living);
    return living;
  }

  /** Runs Slipstream's ramp up to its ceiling, as a long sprint would; returns the bonus built. */
  private double topSpeed() {
    bench.player.setSprinting(true);
    long now = 1_000L;
    for (int update = 0; update < 600; update++) {
      stream.runRamp.update(bench.player, stream.ramp(stream.getActiveLevel(bench.player)), now += 1_000L);
    }
    return stream.bonus(bench.player);
  }

  private void stopSprinting() {
    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, false));
  }

  private void move() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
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
