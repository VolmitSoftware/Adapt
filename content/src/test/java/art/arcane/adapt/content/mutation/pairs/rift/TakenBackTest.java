package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.engine.mutation.engine.MutationEngine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Chronos, second ability: Taken Back undoes the damage you just took when you blink. */
class TakenBackTest {
  private static final Id WITHER = Id.minecraft("wither");
  private static final double FULL = 20D;
  private static final double EPS = 1.0E-6D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillChronos.class));
    clock = new Clock();
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    bench.platform.host().effect(WITHER, EffectCategory.HARMFUL, false);
    RiftArrivalMoves.floor(bench);
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("ender_pearl"), 64));
  }

  @AfterEach
  void stop() {
    ((AdaptationConfig) PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class).getConfig()).enabled = true;
    bench.close();
  }

  @Test
  void aBlinkRestoresTheHealthLostInsideTheWindowAtLevelOne() {
    TakenBack taken = learn(1);

    double lost = hurt(6D, null);
    assertThat(bench.player.health()).isCloseTo(FULL - lost, within(EPS));
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.health()).isCloseTo(FULL, within(EPS));
    assertThat(bench.ready(taken)).as("cooldown running").isFalse();
  }

  @Test
  void aPearlLandingRestoresItToo() {
    learn(1);

    hurt(5D, null);
    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.health()).isCloseTo(FULL, within(EPS));
  }

  @Test
  void healthComesBackToTheRecentPeakNotAboveIt() {
    learn(1);
    bench.player.setHealth(12D);

    hurt(2D, null);
    bench.player.setHealth(14D);
    bench.player.heal(3D);
    double last = hurt(4D, null);
    assertThat(bench.player.health()).isCloseTo(17D - last, within(EPS));
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.health()).as("back to the 17 it had before the last hit, no higher").isCloseTo(17D, within(EPS));
  }

  @Test
  void theCapStopsABigBurstAtLevelOne() {
    learn(1);

    double lost = hurt(14D, null);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(lost).isGreaterThan(8D);
    assertThat(bench.player.health()).as("level 1 caps at 8").isCloseTo(FULL - lost + 8D, within(EPS));
  }

  @Test
  void theCapGrowsWithTheLevel() {
    learn(3);

    hurt(14D, null);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.health()).as("level 3 caps at 16").isCloseTo(FULL, within(EPS));
  }

  @Test
  void theLookBackWindowIsTwoSecondsAtLevelOne() {
    learn(1);

    double lost = hurt(6D, null);
    bench.advance(50);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.health()).as("2.5 s old is outside the 2 s window").isCloseTo(FULL - lost, within(EPS));
  }

  @Test
  void theLookBackWindowIsThreeSecondsAtLevelTwo() {
    learn(2);

    hurt(6D, null);
    bench.advance(50);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.health()).as("inside the 3 s window").isCloseTo(FULL, within(EPS));
  }

  @Test
  void damageFromPlayersIsRestoredAtHalf() {
    learn(1);
    FakePlayer foe = bench.platform.player("Foe", 0.5D, SignatureBench.Y, 2.5D);

    double lost = hurt(8D, foe);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.health()).isCloseTo(FULL - lost / 2D, within(EPS));
  }

  @Test
  void aMixedBurstRestoresTheMobPartInFullAndThePlayerPartAtHalf() {
    learn(3);
    FakePlayer foe = bench.platform.player("Foe", 0.5D, SignatureBench.Y, 2.5D);

    hurt(4D, null);
    double byPlayer = hurt(6D, foe);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.health()).isCloseTo(FULL - byPlayer / 2D, within(EPS));
  }

  @Test
  void playerDamageDoublesTheCooldownAndMobDamageDoesNot() throws ReflectiveOperationException {
    TakenBack taken = learn(1);
    FakePlayer foe = bench.platform.player("Foe", 0.5D, SignatureBench.Y, 2.5D);

    double first = hurt(8D, foe);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    double afterFirst = bench.player.health();
    double second = hurt(8D, foe);
    double hurtAgain = bench.player.health();
    clock.advance(21_000L);
    engineReady(bench.player);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench).add(-10D, 0D, 0D));
    assertThat(afterFirst).isCloseTo(FULL - first / 2D, within(EPS));
    assertThat(bench.player.health()).as("21 s is past 20 s but inside the doubled 40 s").isCloseTo(hurtAgain, within(EPS));

    clock.advance(20_000L);
    engineReady(bench.player);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    assertThat(bench.player.health()).as("past 40 s").isCloseTo(hurtAgain + second / 2D, within(EPS));
    assertThat(taken.cooldownMillis(1)).isEqualTo(20_000L);
  }

  @Test
  void mobDamageLeavesTheNormalCooldown() throws ReflectiveOperationException {
    learn(1);

    hurt(6D, null);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    hurt(6D, null);
    clock.advance(21_000L);
    engineReady(bench.player);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench).add(-10D, 0D, 0D));

    assertThat(bench.player.health()).isCloseTo(FULL, within(EPS));
  }

  @Test
  void theCooldownShrinksWithTheLevel() {
    TakenBack taken = learn(1);

    assertThat(taken.cooldownMillis(1)).isEqualTo(20_000L);
    assertThat(taken.cooldownMillis(2)).isEqualTo(16_000L);
    assertThat(taken.cooldownMillis(3)).isEqualTo(12_000L);
  }

  @Test
  void aBlinkWithNothingToRestoreStartsNoCooldown() {
    TakenBack taken = learn(1);

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.ready(taken)).isTrue();
  }

  @Test
  void aWitherBlocksTheRestoreAndTheCooldownStaysFree() {
    TakenBack taken = learn(1);
    double lost = hurt(6D, null);
    bench.player.addEffect(EffectInstance.of(WITHER, 200, 0));

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.health()).isCloseTo(FULL - lost, within(EPS));
    assertThat(bench.ready(taken)).isTrue();
  }

  @Test
  void aPlainRiftBlinkRestoresNothing() {
    learn(1);
    double lost = hurt(6D, null);

    RiftArrivalMoves.riftBlink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.health()).isCloseTo(FULL - lost, within(EPS));
  }

  @Test
  void aCommandTeleportRestoresNothing() {
    learn(1);
    double lost = hurt(6D, null);

    RiftArrivalMoves.move(bench, RiftArrivalMoves.far(bench), art.arcane.adapt.platform.entity.TeleportCause.COMMAND);

    assertThat(bench.player.health()).isCloseTo(FULL - lost, within(EPS));
  }

  @Test
  void aSecondBlinkAfterARestoreHasNothingLeftToUndo() throws ReflectiveOperationException {
    learn(1);
    hurt(6D, null);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    clock.advance(25_000L);
    engineReady(bench.player);

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench).add(-10D, 0D, 0D));

    assertThat(bench.player.health()).isCloseTo(FULL, within(EPS));
  }

  @Test
  void aVoidSaveBlinkRestoresNothing() {
    TakenBack taken = learn(1);
    VoidSaveBench.ready(bench);
    bench.player.setHealth(FULL);
    double lost = hurt(5D, null);

    VoidSaveBench.escape(bench, new EntityDamageEvent(bench.player, DamageCause.CUSTOM, Id.minecraft("generic"),
        10D * FULL, FinalDamage.IDENTITY));

    assertThat(bench.player.health()).isCloseTo(FULL - lost, within(EPS));
    assertThat(bench.ready(taken)).isTrue();
  }

  @Test
  void aPlayerWithoutTheMutationIsNotHealed() {
    bench.kit.mutate("rift", "chronos");
    noDebt();
    double lost = hurt(6D, null);

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(bench.player.health()).isCloseTo(FULL - lost, within(EPS));
  }

  private TakenBack learn(int level) {
    bench.ability("rift", "chronos", AbilitySlot.SECOND, level);
    TakenBack taken = bench.handler("rift", "chronos", AbilitySlot.SECOND, TakenBack.class);
    assertThat(taken).isNotNull();
    noDebt();
    return taken;
  }

  /** Borrowed Time would defer part of every hit and repay it later; the look-back numbers here are for plain hits. */
  private void noDebt() {
    ((AdaptationConfig) PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class).getConfig()).enabled = false;
  }

  /** The engine measures cooldowns on the wall clock, which the test clock does not move. */
  @SuppressWarnings("unchecked")
  private static void engineReady(PlayerRef player) throws ReflectiveOperationException {
    Field field = MutationEngine.class.getDeclaredField("readyAt");
    field.setAccessible(true);
    ((Map<UUID, Map<String, Long>>) field.get(MutationEngine.current())).remove(player.uuid());
  }

  /** The player takes {@code amount} from {@code from}, a mob or player, or from the world when null; returns what the mutation let through. */
  private double hurt(double amount, EntityRef from) {
    EntityDamageEvent hit;
    if (from == null) {
      hit = new EntityDamageEvent(bench.player, DamageCause.ENTITY_EXPLOSION, Id.minecraft("explosion"), amount,
          FinalDamage.IDENTITY);
    } else {
      hit = new EntityDamageByEntityEvent(bench.player, from, from, DamageCause.ENTITY_ATTACK,
          Id.minecraft(from instanceof FakePlayer ? "player_attack" : "mob_attack"), amount, false, FinalDamage.IDENTITY);
    }
    bench.adapt.post(hit);
    double lost = hit.finalDamage();
    bench.player.setHealth(bench.player.health() - lost);
    return lost;
  }

  /** Wall time moves only when the test says; ticks follow the bench. */
  private final class Clock implements AdaptClock {
    private final long start = System.currentTimeMillis();
    private long offset;

    void advance(long by) {
      offset += by;
    }

    @Override
    public long millis() {
      return start + offset;
    }

    @Override
    public long tick() {
      return bench.platform.host().currentTick();
    }
  }
}
