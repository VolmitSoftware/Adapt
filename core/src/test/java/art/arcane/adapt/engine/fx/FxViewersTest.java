package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FxViewersTest {
  private AdaptCore core;

  @BeforeEach
  void installCore() {
    core = TestCores.install();
  }

  @AfterEach
  void clearCore() {
    FxViewers.reset();
    TestCores.clear();
  }

  @Test
  void snapshotsUsePlayerOwnedPositionCaches() {
    AdaptServer server = mock(AdaptServer.class);
    AdaptPlayer adaptPlayer = mock(AdaptPlayer.class);
    PlayerData data = new PlayerData();
    PlayerRef player = player();
    WorldRef world = world();
    TestCores.setField(core, "adaptServer", server);
    when(server.getOnlineAdaptPlayerSnapshot()).thenReturn(List.of(adaptPlayer));
    when(adaptPlayer.getData()).thenReturn(data);
    when(adaptPlayer.getPlayer()).thenReturn(player);
    when(adaptPlayer.getFxPosition()).thenReturn(new AdaptPlayer.FxPosition(world, 12D, 64D, -8D));

    FxViewers.reset();
    FxViewers.bumpTick();
    FxViewers.Snapshot snapshot = FxViewers.current();

    assertThat(snapshot.viewers(world, 12D, 64D, -8D, 1D)).hasSize(1);
    verify(player, never()).location();
  }

  @Test
  void perViewerEmissionBudgetsResetWithoutRebuildingPositions() {
    AdaptServer server = mock(AdaptServer.class);
    AdaptPlayer adaptPlayer = mock(AdaptPlayer.class);
    PlayerData data = new PlayerData();
    PlayerRef player = player();
    WorldRef world = world();
    TestCores.setField(core, "adaptServer", server);
    when(server.getOnlineAdaptPlayerSnapshot()).thenReturn(List.of(adaptPlayer));
    when(adaptPlayer.getData()).thenReturn(data);
    when(adaptPlayer.getPlayer()).thenReturn(player);
    when(adaptPlayer.getFxPosition()).thenReturn(new AdaptPlayer.FxPosition(world, 0D, 64D, 0D));

    FxViewers.reset();
    FxViewers.bumpTick();
    FxViewers.Snapshot first = FxViewers.current();
    for (int i = 0; i < FxBudget.PER_VIEWER_EMISSION_CAP; i++) {
      assertThat(first.tryEmit(0, FxBudget.PER_VIEWER_EMISSION_CAP)).isTrue();
    }
    assertThat(first.tryEmit(0, FxBudget.PER_VIEWER_EMISSION_CAP)).isFalse();

    FxViewers.bumpTick();
    FxViewers.Snapshot second = FxViewers.current();

    assertThat(second).isSameAs(first);
    assertThat(second.tryEmit(0, FxBudget.PER_VIEWER_EMISSION_CAP)).isTrue();
  }

  @Test
  void anEmissionFromTheLastTickDoesNotGiveThisTickItsBudgetBack() {
    FxViewers.Snapshot snapshot = oneViewerAt(7L);

    tick(8L);
    assertThat(snapshot.tryEmit(0, 1)).isTrue();
    tick(7L);
    assertThat(snapshot.tryEmit(0, 1)).isFalse();
    tick(8L);
    assertThat(snapshot.tryEmit(0, 1)).isFalse();
  }

  @Test
  void anEmissionFromTheLastTickTakesRoomLeftInThisOne() {
    FxViewers.Snapshot snapshot = oneViewerAt(7L);

    tick(8L);
    assertThat(snapshot.tryEmit(0, 2)).isTrue();
    tick(7L);
    assertThat(snapshot.tryEmit(0, 2)).isTrue();
    tick(8L);
    assertThat(snapshot.tryEmit(0, 2)).isFalse();
    tick(9L);
    assertThat(snapshot.tryEmit(0, 2)).isTrue();
  }

  @Test
  void aGameplayEmissionFromTheLastTickDoesNotGiveThisTickItsBudgetBack() {
    FxViewers.Snapshot snapshot = oneViewerAt(7L);

    tick(8L);
    for (int i = 0; i < FxBudget.PER_VIEWER_EMISSION_CAP; i++) {
      assertThat(snapshot.tryEmitGameplay(0)).isTrue();
    }
    tick(7L);
    assertThat(snapshot.tryEmitGameplay(0)).isFalse();
    tick(8L);
    assertThat(snapshot.tryEmitGameplay(0)).isFalse();
  }

  @Test
  void theFirstEmissionCountsWhateverTheTick() {
    for (long stamp : new long[]{0L, 1L, Integer.MAX_VALUE, Integer.MAX_VALUE + 1L, 0xFFFFFFFFL, 1L << 32}) {
      FxViewers.Snapshot snapshot = oneViewerAt(stamp);

      assertThat(snapshot.tryEmit(0, 1)).as("first at %d", stamp).isTrue();
      assertThat(snapshot.tryEmit(0, 1)).as("second at %d", stamp).isFalse();
    }
  }

  @Test
  void theTickMayWrapAround() {
    for (long last : new long[]{Integer.MAX_VALUE, 0xFFFFFFFFL}) {
      FxViewers.Snapshot snapshot = oneViewerAt(last);
      assertThat(snapshot.tryEmit(0, 1)).as("at %d", last).isTrue();

      tick(last + 1L);
      assertThat(snapshot.tryEmit(0, 1)).as("after %d", last).isTrue();
      tick(last);
      assertThat(snapshot.tryEmit(0, 1)).as("late at %d", last).isFalse();
      tick(last + 1L);
      assertThat(snapshot.tryEmit(0, 1)).as("again after %d", last).isFalse();
    }
  }

  /** A new snapshot of one viewer, built at {@code stamp}. */
  private FxViewers.Snapshot oneViewerAt(long stamp) {
    AdaptServer server = mock(AdaptServer.class);
    AdaptPlayer adaptPlayer = mock(AdaptPlayer.class);
    PlayerRef player = player();
    WorldRef world = world();
    TestCores.setField(core, "adaptServer", server);
    when(server.getOnlineAdaptPlayerSnapshot()).thenReturn(List.of(adaptPlayer));
    when(adaptPlayer.getData()).thenReturn(new PlayerData());
    when(adaptPlayer.getPlayer()).thenReturn(player);
    when(adaptPlayer.getFxPosition()).thenReturn(new AdaptPlayer.FxPosition(world, 0D, 64D, 0D));
    FxViewers.reset();
    tick(stamp);
    return FxViewers.current();
  }

  /** Sets the tick the next emission reads, so a thread that read it early can be played back in order. */
  private static void tick(long stamp) {
    try {
      Field field = FxViewers.class.getDeclaredField("TICK_STAMP");
      field.setAccessible(true);
      ((AtomicLong) field.get(null)).set(stamp);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }

  private static PlayerRef player() {
    PlayerRef player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    return player;
  }

  private static WorldRef world() {
    WorldRef world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    return world;
  }
}
