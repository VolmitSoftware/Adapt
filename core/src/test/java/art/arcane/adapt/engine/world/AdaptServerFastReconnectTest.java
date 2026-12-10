package art.arcane.adapt.engine.world;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.chronos.ChronosAccelerate;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerPreLoginEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A client that quits and reconnects at once: the new login's pre-login runs while the old session is still online,
 * and the old session's quit can land before or after the new join. Every step happens inside the save debounce, so
 * the learned adaptation reaches storage only through the old session's final save.
 */
class AdaptServerFastReconnectTest {
  private static final String SKILL = "chronos";
  private static final String MARKER = "qa.reconnect.marker";
  private static final AdaptConfig.SqlSettings.Mode SQLITE = AdaptConfig.SqlSettings.Mode.SQLITE;
  private static final AdaptConfig.SqlSettings.Mode JSON = AdaptConfig.SqlSettings.Mode.JSON;

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;

  @AfterEach
  void stop() {
    if (adapt != null) {
      adapt.close();
      assertThat(adapt.handlerFailures()).isEmpty();
    }
  }

  @Test
  void sqliteQuitBetweenPreloginAndJoinKeepsTheProfileAndItsOwnership() throws Exception {
    reconnect(SQLITE, Order.QUIT_THEN_JOIN, false);
  }

  @Test
  void sqliteQuitAfterTheNewJoinKeepsTheProfileAndItsOwnership() throws Exception {
    reconnect(SQLITE, Order.JOIN_THEN_QUIT, false);
  }

  @Test
  void sqliteReboundPlayerHandleKeepsTheProfileAndItsOwnership() throws Exception {
    reconnect(SQLITE, Order.REBOUND_HANDLE, false);
  }

  @Test
  void sqliteFoliaQuitBetweenPreloginAndJoinKeepsTheProfileAndItsOwnership() throws Exception {
    reconnect(SQLITE, Order.QUIT_THEN_JOIN, true);
  }

  @Test
  void sqliteFoliaQuitBeforeTheNewSessionActivatesKeepsTheProfileAndItsOwnership() throws Exception {
    reconnect(SQLITE, Order.JOIN_THEN_QUIT, true);
  }

  @Test
  void jsonQuitBetweenPreloginAndJoinKeepsTheProfile() throws Exception {
    reconnect(JSON, Order.QUIT_THEN_JOIN, false);
  }

  @Test
  void jsonQuitAfterTheNewJoinKeepsTheProfile() throws Exception {
    reconnect(JSON, Order.JOIN_THEN_QUIT, false);
  }

  @Test
  void jsonReboundPlayerHandleKeepsTheProfile() throws Exception {
    reconnect(JSON, Order.REBOUND_HANDLE, false);
  }

  @Test
  void jsonFoliaQuitBetweenPreloginAndJoinKeepsTheProfile() throws Exception {
    reconnect(JSON, Order.QUIT_THEN_JOIN, true);
  }

  @Test
  void jsonFoliaQuitBeforeTheNewSessionActivatesKeepsTheProfile() throws Exception {
    reconnect(JSON, Order.JOIN_THEN_QUIT, true);
  }

  @Test
  void sqliteReconnectFindsTheProfileReadyAtTheJoin() throws Exception {
    readyAtTheJoin(SQLITE);
  }

  @Test
  void jsonReconnectFindsTheProfileReadyAtTheJoin() throws Exception {
    readyAtTheJoin(JSON);
  }

  private void start(AdaptConfig.SqlSettings.Mode store, boolean folia) {
    platform = TestPlatform.builder(data).build();
    platform.scheduler().regionized(folia);
    adapt = TestAdapt.startPersistent(platform, store, List.of(SkillChronos.class));
  }

  /**
   * Learns an adaptation and gains XP inside the save debounce, reconnects, and checks the joined profile, its
   * ownership, that the retired session never writes again, and what storage holds once every save has landed.
   */
  private void reconnect(AdaptConfig.SqlSettings.Mode store, Order order, boolean folia) throws Exception {
    start(store, folia);
    FakePlayer old = platform.player("Rejoiner", 0.5D, 61D, 0.5D);
    FakePlayer fresh = order == Order.REBOUND_HANDLE ? old : sameAccount(old);
    if (folia) {
      // The account lives in another region, so its entity tasks wait for a tick instead of running inline.
      platform.scheduler().foreign(old);
    }
    AdaptServer server = adapt.core().getAdaptServer();
    String adaptation = accelerate(server).getId().toString();
    UUID playerId = old.uuid();

    AdaptPlayer first = learn(old);
    int maxPower = first.getData().getMaxPower();

    adapt.post(new PlayerPreLoginEvent(playerId, old.name(), true));
    awaitReal(() -> !profileClaims(server).contains(playerId), 10_000L);
    if (order != Order.REBOUND_HANDLE) {
      platform.host().quit(old);
      platform.host().join(fresh);
    }
    switch (order) {
      case QUIT_THEN_JOIN, REBOUND_HANDLE -> {
        adapt.post(new PlayerQuitEvent(old));
        adapt.join(fresh);
      }
      case JOIN_THEN_QUIT -> {
        if (folia) {
          adapt.post(new PlayerJoinEvent(fresh));
        } else {
          adapt.join(fresh);
        }
        adapt.post(new PlayerQuitEvent(old));
      }
    }
    adapt.awaitTicks(() -> server.getOnlineAdaptationLevel(playerId, SKILL, adaptation) > 0, 10_000L);
    AdaptPlayer second = server.getPlayer(fresh);

    assertThat(second).isNotNull().isNotSameAs(first);
    assertThat(second.isRuntimeReady()).isTrue();
    assertThat(first.isRuntimeReady()).isFalse();
    assertThat(second.getData().getSkillLine(SKILL).getAdaptationLevel(adaptation)).isEqualTo(1);
    assertThat(second.getData().getMaxPower()).isEqualTo(maxPower);
    assertThat(second.getData().getUsedPower()).isPositive();
    assertThat(second.getData().getStat(MARKER)).isEqualTo(1D);

    second.getData().addStat(MARKER, 1D);
    platform.scheduler().advance(200);
    Thread.sleep(200L);
    assertThat(server.getPlayer(fresh)).isSameAs(second);
    second.checkpoint().get(10L, TimeUnit.SECONDS);

    first.getData().addStat(MARKER, 40D);
    first.saveNow();
    first.requestSave();
    assertThat(first.checkpoint()).isCompletedExceptionally();
    platform.scheduler().advance(40);
    awaitReal(() -> AdaptCore.get().getPlayerDataPersistenceQueue().pendingCount() == 0, 10_000L);

    PlayerData stored = AdaptPlayer.loadPlayerData(playerId);
    assertThat(stored.getSkillLine(SKILL).getAdaptationLevel(adaptation)).isEqualTo(1);
    assertThat(stored.getStat(MARKER)).isEqualTo(2D);
    second.checkpoint().get(10L, TimeUnit.SECONDS);
    assertThat(server.getPlayer(fresh)).isSameAs(second);
    assertThat(second.isRuntimeReady()).isTrue();
    assertThat(AdaptCore.get().getAdaptServer()).isSameAs(server);

    adapt.post(new PlayerQuitEvent(fresh));
    platform.scheduler().advance(40);
    awaitReal(() -> AdaptCore.get().getPlayerDataPersistenceQueue().pendingCount() == 0, 10_000L);
    PlayerData afterLastQuit = AdaptPlayer.loadPlayerData(playerId);
    assertThat(afterLastQuit.getSkillLine(SKILL).getAdaptationLevel(adaptation)).isEqualTo(1);
    assertThat(afterLastQuit.getStat(MARKER)).isEqualTo(2D);
  }

  /** The quit that ends the old session claims the profile, so the new join activates without a wait. */
  private void readyAtTheJoin(AdaptConfig.SqlSettings.Mode store) throws Exception {
    start(store, false);
    FakePlayer old = platform.player("Rejoiner", 0.5D, 61D, 0.5D);
    FakePlayer fresh = sameAccount(old);
    AdaptServer server = adapt.core().getAdaptServer();
    String adaptation = accelerate(server).getId().toString();
    UUID playerId = old.uuid();
    learn(old);

    adapt.post(new PlayerPreLoginEvent(playerId, old.name(), true));
    awaitReal(() -> !profileClaims(server).contains(playerId), 10_000L);
    platform.host().quit(old);
    platform.host().join(fresh);
    adapt.post(new PlayerQuitEvent(old));
    awaitReal(() -> !profileClaims(server).contains(playerId), 10_000L);
    adapt.post(new PlayerJoinEvent(fresh));

    AdaptPlayer second = server.getPlayer(fresh);
    assertThat(second).isNotNull();
    assertThat(second.getData().getSkillLine(SKILL).getAdaptationLevel(adaptation)).isEqualTo(1);
  }

  private AdaptPlayer learn(FakePlayer player) {
    AdaptPlayer adaptPlayer = adapt.join(player);
    adaptPlayer.getData().giveMasterXp(50_000D);
    adaptPlayer.getData().getSkillLine(SKILL).setAdaptation(accelerate(adapt.core().getAdaptServer()), 1);
    adaptPlayer.getData().addStat(MARKER, 1D);
    adaptPlayer.requestSave();
    assertThat(adaptPlayer.getData().getMaxPower()).isPositive();
    return adaptPlayer;
  }

  private static Adaptation<?> accelerate(AdaptServer server) {
    return server.getSkillRegistry().getAdaptation(ChronosAccelerate.ID);
  }

  private FakePlayer sameAccount(FakePlayer old) {
    return new FakePlayer(old, new Loc(old.world(), 0.5D, 61D, 0.5D));
  }

  @SuppressWarnings("unchecked")
  private static Set<UUID> profileClaims(AdaptServer server) {
    try {
      Field field = AdaptServer.class.getDeclaredField("onlineProfileClaims");
      field.setAccessible(true);
      return (Set<UUID>) field.get(server);
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }

  private static void awaitReal(BooleanSupplier condition, long timeoutMillis) throws InterruptedException {
    long deadline = System.currentTimeMillis() + timeoutMillis;
    while (!condition.getAsBoolean()) {
      if (System.currentTimeMillis() > deadline) {
        throw new AssertionError("Condition not reached within " + timeoutMillis + " ms");
      }
      Thread.sleep(10L);
    }
  }

  private enum Order {
    /** Paper, Spigot and Folia: the new login's pre-login, the old connection's quit, then the new join. */
    QUIT_THEN_JOIN,
    /** The old connection's quit lands after the new join; on Folia, before the new session activates. */
    JOIN_THEN_QUIT,
    /** One player handle rebound to the new connection: pre-login, quit and join on the same handle. */
    REBOUND_HANDLE
  }
}
