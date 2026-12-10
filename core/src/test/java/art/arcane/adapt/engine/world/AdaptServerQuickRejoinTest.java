package art.arcane.adapt.engine.world;

import art.arcane.adapt.platform.event.player.PlayerPreLoginEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AdaptServerQuickRejoinTest {
  private static final String MARKER = "qa.rejoin.marker";

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Rejoiner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of());
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  /** Holding the operation lock keeps any claim from finishing, so a claim the pre-login started would still show. */
  @Test
  void preloginWhileTheOldSessionIsOnlineClaimsOnlyOnceItsQuitHasSaved() throws Exception {
    AdaptPlayer first = adapt.join(player);
    first.getData().addStat(MARKER, 1D);
    first.saveNow();
    first.getData().addStat(MARKER, 1D);

    AdaptServer server = adapt.core().getAdaptServer();
    UUID playerId = player.uuid();
    synchronized (playerOperationLock(server, playerId)) {
      adapt.post(new PlayerPreLoginEvent(playerId, player.name(), true));
      assertThat(profileClaims(server)).doesNotContain(playerId);

      adapt.post(new PlayerQuitEvent(player));
      assertThat(profileClaims(server)).contains(playerId);
    }

    AdaptPlayer second = adapt.join(player);

    assertThat(second).isNotSameAs(first);
    assertThat(second.getData().getStat(MARKER)).isEqualTo(2D);
  }

  private static Object playerOperationLock(AdaptServer server, UUID playerId) throws Exception {
    Method method = AdaptServer.class.getDeclaredMethod("playerOperationLock", UUID.class);
    method.setAccessible(true);
    return method.invoke(server, playerId);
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
}
