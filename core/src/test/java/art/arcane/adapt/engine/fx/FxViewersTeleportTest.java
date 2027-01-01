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

/** Who an effect reaches in the tick a player teleports, and what a teleport leaves of the budgets, on a running core. */
class FxViewersTeleportTest {
  private static final int HEARD = 3;
  private static final int WINDOW_TICKS = 5;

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

  @Test
  void aTeleportKeepsWhatAPlayerHeardAndSaw() {
    FxViewers.bumpTick();
    FxViewers.Snapshot before = FxViewers.current();
    assertThat(before.tryHear(before.indexOf(player), HEARD, HEARD)).isTrue();
    assertThat(before.tryEmit(before.indexOf(player), 1)).isTrue();

    adapt.post(new PlayerTeleportEvent(player, home, far, TeleportCause.PLUGIN));
    FxViewers.Snapshot after = FxViewers.current();

    assertThat(after).isNotSameAs(before);
    assertThat(after.tryHear(after.indexOf(player), 1, HEARD)).isFalse();
    assertThat(after.tryEmit(after.indexOf(player), 1)).isFalse();
  }

  @Test
  void anEffectStartedBeforeATeleportStillCountsWithTheOnesAfterIt() {
    FxViewers.Snapshot before = FxViewers.current();
    adapt.post(new PlayerTeleportEvent(player, home, far, TeleportCause.PLUGIN));
    FxViewers.Snapshot after = FxViewers.current();

    assertThat(before.tryHear(before.indexOf(player), HEARD, HEARD)).isTrue();

    assertThat(after.tryHear(after.indexOf(player), 1, HEARD)).isFalse();
  }

  @Test
  void teleportsEveryTickDoNotKeepASoundWindowOpen() {
    FxViewers.Snapshot before = FxViewers.current();
    before.tryHear(before.indexOf(player), HEARD, HEARD);

    for (int tick = 0; tick < WINDOW_TICKS; tick++) {
      FxViewers.bumpTick();
      adapt.post(new PlayerTeleportEvent(player, home, far, TeleportCause.PLUGIN));
      FxViewers.current();
    }

    FxViewers.Snapshot next = FxViewers.current();
    assertThat(next.tryHear(next.indexOf(player), 1, HEARD)).isTrue();
  }

  private static int viewersAt(Loc at) {
    return FxViewers.current().viewers(at.world(), at.x(), at.y(), at.z(), FxViewers.DEFAULT_CULL_RADIUS).length;
  }
}
