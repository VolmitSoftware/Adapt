package art.arcane.adapt.engine.xp;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.mutation.engine.FarmRules;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A handler registered after the core provenance listener, as lazily built signatures and re-activated adaptations are,
 * runs after the break mark at MONITOR; it and the drop handlers must still read the block as it was before the break.
 */
class PlacedThroughBreakTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakeWorld world;
  private FakePlayer player;
  private Probe probe;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Mason", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    probe = new Probe();
    adapt.core().getRegistrar().register(probe);
  }

  @AfterEach
  void stop() {
    adapt.core().getRegistrar().unregister(probe);
    AdaptPorts.uninstall(WorldDataPort.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aLateMonitorBreakHandlerAndTheDropHandlerSeeABlockThePlayerPlaced() {
    world.set(3, 64, 0, "stone");
    BlockRef block = world.blockAt(3, 64, 0);
    XpProvenance.recordPlacement(block, null);

    assertThat(platform.protection().attemptBreak(player, block)).isTrue();

    assertThat(probe.seen).containsExactly("break placed", "drop placed");
  }

  @Test
  void aLateMonitorBreakHandlerAndTheDropHandlerSeeANaturalBlockAsNatural() {
    world.set(3, 64, 0, "stone");
    BlockRef block = world.blockAt(3, 64, 0);

    assertThat(platform.protection().attemptBreak(player, block)).isTrue();

    assertThat(probe.seen).containsExactly("break natural", "drop natural");
  }

  @Test
  void aTickAfterTheBreakTheSpotIsNoLongerPlacedButReplacingItIsDenied() {
    world.set(3, 64, 0, "stone");
    BlockRef block = world.blockAt(3, 64, 0);
    XpProvenance.recordPlacement(block, null);

    platform.protection().attemptBreak(player, block);
    platform.scheduler().advance(2);

    assertThat(XpProvenance.wasPlaced(block)).isFalse();
    assertThat(XpProvenance.isPlayerPlaced(block)).isFalse();
    assertThat(XpProvenance.isReplaceDenied(block)).isTrue();
  }

  @Test
  void placingAgainInTheBreakTickIsAFreshPlacementAndStillDenied() {
    world.set(3, 64, 0, "stone");
    BlockRef block = world.blockAt(3, 64, 0);
    XpProvenance.recordPlacement(block, null);

    platform.protection().attemptBreak(player, block);
    world.set(3, 64, 0, "stone");
    XpProvenance.recordPlacement(block, null);
    platform.scheduler().advance(2);

    assertThat(XpProvenance.wasPlaced(block)).isTrue();
    assertThat(XpProvenance.isReplaceDenied(block)).isTrue();
  }

  public static final class Probe {
    private final List<String> seen = new ArrayList<>();

    @Handle(priority = EventPriority.MONITOR)
    public void on(BlockBreakEvent e) {
      seen.add("break " + read(e.block()));
    }

    @Handle(priority = EventPriority.NORMAL)
    public void on(BlockDropItemEvent e) {
      seen.add("drop " + read(e.block()));
    }

    private static String read(BlockRef block) {
      boolean placed = XpProvenance.wasPlaced(block);
      if (placed != XpProvenance.isPlayerPlaced(block) || placed != XpProvenance.hasPermanentPlayerModification(block)
          || placed != FarmRules.farmed(block)) {
        return "mixed";
      }
      return placed ? "placed" : "natural";
    }
  }
}
