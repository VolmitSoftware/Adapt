package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Chronos, third ability: Deferred Wounds spreads what gets past Iron Stomach and food pays it off. */
class DeferredWoundsTest {
  private static final double HIT = 10D;
  private static final double BURST = 36D;
  private static final int HUNGRY = 12;

  @TempDir
  Path data;

  private HerbalismChronosBench pair;
  private SecondChance chance;
  private FakeLiving brute;
  private FakePlayer player;

  @BeforeEach
  void start() {
    pair = new HerbalismChronosBench(data);
    pair.bench.upgrade("herbalism", IronStomach.class, 1);
    chance = pair.bench.upgrade("chronos", SecondChance.class, 1);
    brute = pair.zombie(0.5D, -2D);
    player = pair.bench.player;
    player.setHealth(20D);
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  @Test
  void theRemainderLandsOverTheSpreadInsteadOfAtOnce() {
    DeferredWounds wounds = pair.learn(AbilitySlot.THIRD, 1, DeferredWounds.class);
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      EntityDamageByEntityEvent hit = pair.struckBy(brute, HIT);
      double pending = wounds.pending(player);

      assertThat(hit.damage()).isZero();
      assertThat(pending).isGreaterThan(0D);
      assertThat(player.health()).isEqualTo(20D);

      int spread = wounds.getConfig().spreadTicksByLevel[0];
      pair.bench.advance(spread / 2);
      assertThat(20D - player.health()).isCloseTo(pending / 2D, within(1.0E-6D));
      pair.bench.advance(spread / 2);
      assertThat(20D - player.health()).isCloseTo(pending, within(1.0E-6D));
      assertThat(wounds.pending(player)).isZero();
      assertThat(cues.sent(DeferredWounds.CUE)).isTrue();
    }
  }

  @Test
  void foodGainedCancelsPendingPointForPoint() {
    DeferredWounds wounds = pair.learn(AbilitySlot.THIRD, 1, DeferredWounds.class);
    pair.feed(HUNGRY, 0F);
    pair.struckBy(brute, HIT);
    double pending = wounds.pending(player);
    int food = player.foodLevel();
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      player.setFoodLevel(food + 2);
      pair.bench.advance(wounds.getConfig().sliceTicks);

      int slices = wounds.getConfig().spreadTicksByLevel[0] / wounds.getConfig().sliceTicks;
      assertThat(wounds.pending(player)).isCloseTo((pending - 2D) * (slices - 1) / slices, within(1.0E-6D));
      assertThat(player.foodLevel()).isEqualTo(food);
      assertThat(cues.sent(DeferredWounds.PAID_CUE)).isTrue();
    }
  }

  @Test
  void enoughFoodClearsThePool() {
    DeferredWounds wounds = pair.learn(AbilitySlot.THIRD, 1, DeferredWounds.class);
    pair.feed(HUNGRY, 0F);
    pair.struckBy(brute, HIT);
    int food = player.foodLevel();

    player.setFoodLevel(20);
    pair.bench.advance(wounds.getConfig().spreadTicksByLevel[0]);

    assertThat(wounds.pending(player)).isZero();
    assertThat(player.health()).isEqualTo(20D);
    assertThat(player.foodLevel()).isLessThan(20).isGreaterThanOrEqualTo(food);
  }

  @Test
  void whatOverflowsThePoolLandsAtOnceAndAHigherLevelHoldsMore() {
    DeferredWounds wounds = pair.learn(AbilitySlot.THIRD, 1, DeferredWounds.class);
    EntityDamageByEntityEvent low = pair.struckBy(brute, BURST);
    assertThat(wounds.pending(player)).isCloseTo(wounds.getConfig().poolCapByLevel[0], within(1.0E-6D));
    assertThat(low.damage()).isGreaterThan(0D);

    pair.bench.advance(wounds.getConfig().spreadTicksByLevel[0]);
    pair.learn(AbilitySlot.THIRD, 3, DeferredWounds.class);
    pair.feed(20, 5F);
    player.setHealth(20D);
    pair.struckBy(brute, BURST * 2D);

    assertThat(wounds.pending(player)).isCloseTo(wounds.getConfig().poolCapByLevel[2], within(1.0E-6D));
  }

  @Test
  void lethalPendingDamageStillKills() {
    DeferredWounds wounds = pair.learn(AbilitySlot.THIRD, 1, DeferredWounds.class);
    player.setHealth(2D);
    pair.struckBy(brute, HIT);
    assertThat(wounds.pending(player)).isGreaterThan(2D);

    pair.bench.advance(wounds.getConfig().spreadTicksByLevel[0]);

    assertThat(player.health()).isZero();
  }

  @Test
  void aSecondChanceSaveClearsThePool() throws ReflectiveOperationException {
    DeferredWounds wounds = pair.learn(AbilitySlot.THIRD, 1, DeferredWounds.class);
    pair.struckBy(brute, HIT);
    assertThat(wounds.pending(player)).isGreaterThan(0D);

    Method notify = SecondChance.class.getDeclaredMethod("notifyObservers", PlayerRef.class,
        SecondChance.Return.class, boolean.class);
    notify.setAccessible(true);
    Loc here = player.location();
    notify.invoke(chance, player, new SecondChance.Return(here, here, 0L, 0L, true), false);
    pair.bench.advance(wounds.getConfig().spreadTicksByLevel[0]);

    assertThat(wounds.pending(player)).isZero();
    assertThat(player.health()).isEqualTo(20D);
  }

  @Test
  void healingDoesNotCancelPending() {
    DeferredWounds wounds = pair.learn(AbilitySlot.THIRD, 1, DeferredWounds.class);
    player.setHealth(10D);
    pair.struckBy(brute, HIT);
    double pending = wounds.pending(player);

    player.heal(5D);
    pair.bench.advance(wounds.getConfig().spreadTicksByLevel[0]);

    assertThat(player.health()).isCloseTo(15D - pending, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityTheHitLandsAtOnce() {
    EntityDamageByEntityEvent hit = pair.struckBy(brute, HIT);

    assertThat(hit.damage()).isGreaterThan(0D);
  }
}
