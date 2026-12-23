package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.internal.LevelGate;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.RuntimeSpy;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestContent;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.invocation.InvocationOnMock;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChronosBorrowedTimeDamageTest {
  @TempDir
  Path dataDirectory;

  private TestAdapt adapt;

  @BeforeEach
  void setUp() {
    adapt = TestAdapt.start(TestPlatform.builder(dataDirectory).build(), List.of());
  }

  @AfterEach
  void tearDown() {
    adapt.close();
  }

  @Test
  void paybackDamageCannotDeferItselfAndRestoresNestedState() {
    ChronosDebt debt = debt(TestContent.adaptation(Id.adapt("chronos"), ChronosBorrowedTime::new));

    assertThat(debt.isPaying()).isFalse();
    debt.whilePaying(() -> {
      assertThat(debt.isPaying()).isTrue();
      debt.whilePaying(() -> assertThat(debt.isPaying()).isTrue());
      assertThat(debt.isPaying()).isTrue();
    });
    assertThat(debt.isPaying()).isFalse();
  }

  @Test
  void aPaybackPulseFromOneDebtIsNeverDeferredByAnother() {
    ChronosDebt borrowed = debt(TestContent.adaptation(Id.adapt("chronos"), ChronosBorrowedTime::new));
    ChronosDebt other = debt(TestContent.adaptation(Id.adapt("chronos"), ChronosBorrowedTime::new));

    borrowed.whilePaying(() -> assertThat(other.isPaying()).isTrue());
    assertThat(other.isPaying()).isFalse();
  }

  @Test
  void deferredDebtRoundTripsAndOnlyAdvancesOnCommit() {
    Deque<ChronosDebt.DeferredDamage> debt = new ConcurrentLinkedDeque<>();
    debt.add(new ChronosDebt.DeferredDamage(2.5D, 2));
    debt.add(new ChronosDebt.DeferredDamage(0.5D, 1));

    String encoded = ChronosDebt.encodeDeferredDamage(debt);
    Deque<ChronosDebt.DeferredDamage> restored =
        ChronosDebt.decodeDeferredDamage(encoded);

    assertThat(ChronosDebt.pendingPulseAmount(restored)).isEqualTo(3D);
    assertThat(restored).extracting(ChronosDebt.DeferredDamage::pulsesRemaining)
        .containsExactly(2, 1);

    ChronosDebt.commitDebtPulse(restored);

    assertThat(ChronosDebt.pendingPulseAmount(restored)).isEqualTo(2.5D);
    assertThat(restored).extracting(ChronosDebt.DeferredDamage::pulsesRemaining)
        .containsExactly(1);

    ChronosDebt.commitDebtPulse(restored);
    assertThat(restored).isEmpty();
  }

  @Test
  void malformedPersistentDebtIsRejected() {
    assertThatThrownBy(() -> ChronosDebt.decodeDeferredDamage("NaN,4"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ChronosDebt.decodeDeferredDamage("2.0,0"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ChronosDebt.decodeDeferredDamage("broken"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void cancelledHitCreatesNoDebtOrDeferredDamageCredit() throws Exception {
    QuietBorrowedTime borrowedTime = QuietBorrowedTime.create();
    PlayerRef player = damagePlayer();
    EntityDamageEvent hit = damage(player, 100D, 8D);

    borrowedTime.on(hit);
    hit.setCancelled(true);
    borrowedTime.finishDamage(hit);

    assertThat(deferred(borrowedTime)).isEmpty();
    assertThat(borrowedTime.damageCredit).isZero();
    verify(player.data(), never()).set(any(), any());
  }

  @Test
  void acceptedHitOwesTheHealthDamageActuallyDeferred() throws Exception {
    QuietBorrowedTime borrowedTime = QuietBorrowedTime.create();
    PlayerRef player = damagePlayer();
    EntityDamageEvent hit = damage(player, 10D, 8D);

    borrowedTime.on(hit);
    assertThat(hit.finalDamage()).isZero();
    borrowedTime.finishDamage(hit);
    borrowedTime.finishDamage(hit);

    assertThat(deferred(borrowedTime).get(player.uuid())).hasSize(1);
    assertThat(ChronosDebt.pendingPulseAmount(deferred(borrowedTime).get(player.uuid())))
        .isEqualTo(0.2D);
    assertThat(borrowedTime.damageCredit).isEqualTo(2D);
  }

  @Test
  void nestedHitsCommitIndependentlyAndCancellationKeepsExistingDebt() throws Exception {
    QuietBorrowedTime borrowedTime = QuietBorrowedTime.create();
    PlayerRef player = damagePlayer();
    EntityDamageEvent outer = damage(player, 10D, 0D);
    EntityDamageEvent inner = damage(player, 20D, 0D);

    borrowedTime.on(outer);
    borrowedTime.on(inner);
    borrowedTime.finishDamage(inner);
    outer.setCancelled(true);
    borrowedTime.finishDamage(outer);

    assertThat(deferred(borrowedTime).get(player.uuid())).hasSize(1);
    assertThat(borrowedTime.damageCredit).isEqualTo(8D);
  }

  @Test
  void monitorCopyOfAHitPairsWithItsOwnHighestCopyByDispatchId() throws Exception {
    QuietBorrowedTime borrowedTime = QuietBorrowedTime.create();
    PlayerRef player = damagePlayer();
    EntityDamageEvent outerHighest = damage(player, 10D, 0D);
    EntityDamageEvent innerHighest = damage(player, 20D, 0D);

    borrowedTime.on(outerHighest);
    borrowedTime.on(innerHighest);
    EntityDamageEvent outerMonitor = damage(player, 6D, 0D);
    outerMonitor.setDispatchId(outerHighest.dispatchId());
    borrowedTime.finishDamage(outerMonitor);

    assertThat(borrowedTime.damageCredit).isEqualTo(4D);

    EntityDamageEvent unrelatedMonitor = damage(player, 12D, 0D);
    borrowedTime.finishDamage(unrelatedMonitor);
    assertThat(borrowedTime.damageCredit).isEqualTo(4D);

    EntityDamageEvent innerMonitor = damage(player, 12D, 0D);
    innerMonitor.setDispatchId(innerHighest.dispatchId());
    borrowedTime.finishDamage(innerMonitor);
    assertThat(borrowedTime.damageCredit).isEqualTo(12D);
    assertThat(deferred(borrowedTime).get(player.uuid())).hasSize(2);
  }

  @Test
  void persistenceFailureRetainsDebtAlreadyGrantedByTheHit() throws Exception {
    QuietBorrowedTime borrowedTime = QuietBorrowedTime.create();
    PlayerRef player = damagePlayer();
    DataHolder data = player.data();
    doThrow(new IllegalStateException("Storage unavailable"))
        .when(data).set(any(), any());
    EntityDamageEvent hit = damage(player, 10D, 0D);

    borrowedTime.on(hit);
    borrowedTime.finishDamage(hit);

    assertThat(deferred(borrowedTime).get(player.uuid())).hasSize(1);
    assertThat(borrowedTime.damageCredit).isEqualTo(4D);
  }

  @Test
  void invulnerabilityPreservesDebtUntilEveryPulseCanBeApplied() throws Exception {
    QuietBorrowedTime borrowedTime = QuietBorrowedTime.create();
    PlayerRef player = mock(PlayerRef.class);
    DataHolder data = mock(DataHolder.class);
    UUID id = UUID.randomUUID();
    when(player.uuid()).thenReturn(id);
    when(player.isOnline()).thenReturn(true);
    when(player.health()).thenReturn(16.4D);
    when(player.data()).thenReturn(data);
    when(player.maxNoDamageTicks()).thenReturn(20);
    when(player.noDamageTicks()).thenReturn(11);
    Deque<ChronosDebt.DeferredDamage> queue = new ConcurrentLinkedDeque<>();
    queue.add(new ChronosDebt.DeferredDamage(0.24D, 10));
    deferred(borrowedTime).put(id, queue);
    ChronosDebt debt = debt(borrowedTime);

    debt.settle(player, queue);

    assertThat(ChronosDebt.encodeDeferredDamage(queue)).isEqualTo("0.24,10");
    assertThat(deferred(borrowedTime)).containsEntry(id, queue);
    assertThat(borrowedTime.paybacks).isEmpty();
    verify(data, never()).set(any(), any());
    verify(data, never()).remove(any(DataKey.class));

    when(player.noDamageTicks()).thenReturn(10);
    debt.settle(player, queue);
    verify(data).set(any(), eq("0.24,9"));
    for (int pulse = 1; pulse < 10; pulse++) {
      debt.settle(player, queue);
    }

    assertThat(borrowedTime.paybacks).hasSize(10).allMatch(amount -> amount == 0.24D);
    assertThat(queue).isEmpty();
    assertThat(deferred(borrowedTime)).doesNotContainKey(id);
    verify(data).remove(any(DataKey.class));
  }

  @Test
  void aPaybackPulseWhoseDamageIsCancelledStaysOwed() throws Exception {
    QuietBorrowedTime borrowedTime = QuietBorrowedTime.create();
    borrowedTime.cancelPaybacks = true;
    PlayerRef player = mock(PlayerRef.class);
    DataHolder data = mock(DataHolder.class);
    UUID id = UUID.randomUUID();
    when(player.uuid()).thenReturn(id);
    when(player.isOnline()).thenReturn(true);
    when(player.health()).thenReturn(16D);
    when(player.data()).thenReturn(data);
    when(player.maxNoDamageTicks()).thenReturn(20);
    Deque<ChronosDebt.DeferredDamage> queue = new ConcurrentLinkedDeque<>();
    queue.add(new ChronosDebt.DeferredDamage(0.5D, 3));
    deferred(borrowedTime).put(id, queue);
    ChronosDebt debt = debt(borrowedTime);

    debt.settle(player, queue);

    assertThat(borrowedTime.paybacks).hasSize(1);
    assertThat(ChronosDebt.encodeDeferredDamage(queue)).isEqualTo("0.5,3");
    assertThat(deferred(borrowedTime)).containsEntry(id, queue);
    verify(data, never()).set(any(), any());

    borrowedTime.cancelPaybacks = false;
    debt.settle(player, queue);

    assertThat(ChronosDebt.encodeDeferredDamage(queue)).isEqualTo("0.5,2");
  }

  @Test
  void logoutPersistsDebtBeforeDroppingTheRuntimeCopy() throws Exception {
    ChronosBorrowedTime borrowedTime = TestContent.adaptation(Id.adapt("chronos"), ChronosBorrowedTime::new);
    PlayerRef player = mock(PlayerRef.class);
    DataHolder data = mock(DataHolder.class);
    UUID playerId = UUID.randomUUID();
    PlayerQuitEvent event = new PlayerQuitEvent(player);
    when(player.uuid()).thenReturn(playerId);
    when(player.data()).thenReturn(data);
    deferred(borrowedTime).put(
        playerId,
        new ConcurrentLinkedDeque<>(
            List.of(new ChronosDebt.DeferredDamage(1D, 2))
        )
    );

    borrowedTime.on(event);

    assertThat(deferred(borrowedTime)).doesNotContainKey(playerId);
    verify(data).set(any(), eq("1.0,2"));
    verify(data, never()).remove(any(DataKey.class));
  }

  @SuppressWarnings("unchecked")
  private static Map<UUID, Deque<ChronosDebt.DeferredDamage>> deferred(
      ChronosBorrowedTime borrowedTime
  ) throws Exception {
    Field field = ChronosBorrowedTime.class.getDeclaredField("deferred");
    field.setAccessible(true);
    return (Map<UUID, Deque<ChronosDebt.DeferredDamage>>) field.get(borrowedTime);
  }

  private static ChronosDebt debt(ChronosBorrowedTime borrowedTime) {
    try {
      Field field = ChronosBorrowedTime.class.getDeclaredField("debt");
      field.setAccessible(true);
      return (ChronosDebt) field.get(borrowedTime);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(error);
    }
  }

  private static final class QuietBorrowedTime extends ChronosBorrowedTime {
    private final List<Double> paybacks = new ArrayList<>();
    private double damageCredit;
    private boolean cancelPaybacks;

    private static QuietBorrowedTime create() {
      QuietBorrowedTime borrowedTime = TestContent.adaptation(Id.adapt("chronos"), QuietBorrowedTime::new);
      AdaptationHost runtime = RuntimeSpy.install(borrowedTime, borrowedTime);
      doReturn(5).when(runtime).activeLevel(any(), any(LevelGate.class), any(), any(), any(), anyBoolean());
      doAnswer(call -> {
        borrowedTime.damageCredit += call.<Double>getArgument(2);
        return null;
      }).when(runtime).addStat(any(PlayerRef.class), anyString(), anyDouble());
      doAnswer(call -> {
        assertThat(debt(borrowedTime).isPaying()).isTrue();
        borrowedTime.paybacks.add(call.<Double>getArgument(1));
        if (borrowedTime.cancelPaybacks) {
          EntityDamageEvent payback = damage(call.getArgument(0), call.<Double>getArgument(1), 0D);
          payback.setCancelled(true);
          borrowedTime.finishDamage(payback);
        }
        return null;
      }).when(runtime).applyPlayerDamage(any(PlayerRef.class), anyDouble());
      return borrowedTime;
    }

    @Override
    void emitDeferralFeedback(PlayerRef player) {
    }

    @Override
    void emitPaybackFeedback(PlayerRef player, double damage, boolean cleared) {
    }
  }

  @Test
  void twoDebtsDueInTheSameTickBothPay() {
    AtomicInteger cooldown = new AtomicInteger();
    PlayerRef player = damagePlayer();
    when(player.isOnline()).thenReturn(true);
    when(player.health()).thenReturn(16D);
    when(player.maxNoDamageTicks()).thenReturn(20);
    when(player.noDamageTicks()).thenAnswer((InvocationOnMock call) -> cooldown.get());
    when(player.lastHurtAmount()).thenReturn(0.5D);
    doAnswer((InvocationOnMock call) -> {
      cooldown.set(call.<Integer>getArgument(0));
      return null;
    }).when(player).setNoDamageTicks(anyInt());
    List<Double> first = new ArrayList<>();
    List<Double> second = new ArrayList<>();

    settleOne(player, "first_debt", first);
    settleOne(player, "second_debt", second);

    assertThat(first).containsExactly(0.5D);
    assertThat(second).containsExactly(0.5D);
  }

  private static void settleOne(PlayerRef player, String key, List<Double> paid) {
    Map<UUID, Deque<ChronosDebt.DeferredDamage>> owed = new ConcurrentHashMap<>();
    Deque<ChronosDebt.DeferredDamage> queue = new ConcurrentLinkedDeque<>(List.of(new ChronosDebt.DeferredDamage(0.5D, 10)));
    owed.put(player.uuid(), queue);
    ChronosDebt.Hooks hooks = new ChronosDebt.Hooks() {
      @Override
      public void pay(PlayerRef target, double damage) {
        paid.add(damage);
      }

      @Override
      public void deferred(PlayerRef target, double amount) {
      }

      @Override
      public void paid(PlayerRef target, double damage, boolean cleared) {
      }
    };
    new ChronosDebt(DataKey.adapt(key, DataCodecs.STRING), owed, new ConcurrentHashMap<>(), hooks).settle(player, queue);
  }

  private static PlayerRef damagePlayer() {
    PlayerRef player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    when(player.data()).thenReturn(mock(DataHolder.class));
    return player;
  }

  private static EntityDamageEvent damage(PlayerRef player, double damage, double absorption) {
    return new EntityDamageEvent(player, DamageCause.CUSTOM, Id.minecraft("generic"), damage,
        base -> base - Math.min(base, absorption));
  }
}
