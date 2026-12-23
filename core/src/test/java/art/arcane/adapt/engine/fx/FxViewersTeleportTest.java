package art.arcane.adapt.engine.fx;

import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Who an effect reaches in the tick a player teleports, on a running core. */
class FxViewersTeleportTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private Loc home;
  private Loc far;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Traveller", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of());
    adapt.join(player);
    platform.scheduler().advance(1);
    home = player.location();
    far = home.add(512D, 0D, 0D);
    FxViewers.current();
  }

  @AfterEach
  void stop() {
    adapt.close();
    FxViewers.reset();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aTeleportedPlayerIsAViewerAtTheNewPlaceInTheSameTick() {
    adapt.post(new PlayerTeleportEvent(player, home, far, TeleportCause.PLUGIN));

    assertThat(viewersAt(far)).isEqualTo(1);
    assertThat(viewersAt(home)).isZero();
  }

  @Test
  void aRefusedTeleportLeavesTheViewerWhereItWas() {
    adapt.post(new PlayerTeleportEvent(player, home, home, TeleportCause.PLUGIN));
    PlayerTeleportEvent refused = new PlayerTeleportEvent(player, home, far, TeleportCause.PLUGIN);
    refused.setCancelled(true);

    adapt.post(refused);

    assertThat(viewersAt(home)).isEqualTo(1);
    assertThat(viewersAt(far)).isZero();
  }

  private static int viewersAt(Loc at) {
    return FxViewers.current().countViewers(at.world(), at.x(), at.y(), at.z(), FxViewers.DEFAULT_CULL_RADIUS);
  }
}
