package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.protection.ProtectionProbePort;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** An elevator only carries a player to the other end when protections let them use that elevator. */
class ArchitectElevatorAccessTest {
  private static final int TOP = 70;
  private static final int BOTTOM = 62;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Rider", 0.5D, TOP + 1D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    AdaptPlayer profile = adapt.join(player);
    ArchitectElevator elevator = (ArchitectElevator) adapt.core().getAdaptServer().getSkillRegistry()
        .getAdaptation(ArchitectElevator.ID);
    profile.getData().getSkillLine("architect").setAdaptation((Adaptation<?>) elevator, 1);
    place(elevator, BOTTOM);
    place(elevator, TOP);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ProtectionProbePort.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void sneakingRidesDownToAnElevatorYouMayUse() {
    adapt.post(new PlayerToggleSneakEvent(player, true));
    platform.scheduler().advance(2);

    assertThat(player.location().blockY()).isEqualTo(BOTTOM + 1);
  }

  @Test
  void anElevatorInsideLandYouMayNotUseNeverTakesYouIn() {
    AdaptPorts.install(ProtectionProbePort.class, new ProtectionProbePort() {
      @Override
      public boolean probeUse(PlayerRef actor, BlockRef target) {
        return target.y() != BOTTOM;
      }
    });

    adapt.post(new PlayerToggleSneakEvent(player, true));
    platform.scheduler().advance(2);

    assertThat(player.location().blockY()).isEqualTo(TOP + 1);
  }

  private void place(ArchitectElevator elevator, int y) {
    world.set(new BlockPos(0, y, 0), FakeBlockState.of("note_block"));
    BlockRef block = world.blockAt(0, y, 0);
    adapt.post(new BlockPlaceEvent(player, block, FakeBlockState.of("air"), block.relative(BlockFace.DOWN),
        elevator.getElevatorItem(), Hand.MAIN_HAND));
  }
}
