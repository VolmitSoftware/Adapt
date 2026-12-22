package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.world.RedstonePort;
import art.arcane.adapt.content.item.BoundRedstoneTorch;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** A remote switches a lamp, bulb, door, trapdoor or gate and leaves it so; a pulse without a remote still restores. */
class ArchitectWirelessRedstoneToggleTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ArchitectWirelessRedstone wireless;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class));
    for (Adaptation<?> adaptation : bench.registry.getSkill("architect").getAdaptations()) {
      if (adaptation instanceof ArchitectWirelessRedstone found) {
        wireless = found;
        bench.profile.getData().getSkillLine("architect").setAdaptation(found, 1);
      }
    }
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(RedstonePort.class);
    bench.close();
  }

  @Test
  void aRemoteLightsALampAndItStaysLit() {
    BlockRef lamp = set(4, FakeBlockState.of("redstone_lamp").with("lit", "false"));

    remote(lamp);
    bench.advance(40);

    assertThat(lamp.state().property("lit")).isEqualTo("true");
  }

  @Test
  void theNextRemotePulseTurnsTheLampOff() {
    BlockRef lamp = set(4, FakeBlockState.of("redstone_lamp").with("lit", "false"));
    remote(lamp);
    bench.advance(40);

    remote(lamp);
    bench.advance(40);

    assertThat(lamp.state().property("lit")).isEqualTo("false");
  }

  @Test
  void aRemoteOpensBothHalvesOfADoorAndLeavesThemOpen() {
    BlockRef lower = set(4, FakeBlockState.of("oak_door").with("half", "lower").with("hinge", "left").with("open", "false"));
    BlockRef upper = set(5, FakeBlockState.of("oak_door").with("half", "upper").with("hinge", "left").with("open", "false"));

    remote(lower);
    bench.advance(40);

    assertThat(lower.state().property("open")).isEqualTo("true");
    assertThat(upper.state().property("open")).isEqualTo("true");
  }

  @Test
  void aRemoteTogglesTheLampItselfWhereARealSignalExists() {
    List<BlockRef> signals = new CopyOnWriteArrayList<>();
    AdaptPorts.install(RedstonePort.class, new RedstonePort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public boolean pulse(BlockRef target, int power, int ticks) {
        signals.add(target);
        return true;
      }
    });
    BlockRef lamp = set(4, FakeBlockState.of("redstone_lamp").with("lit", "false"));

    remote(lamp);
    bench.advance(40);

    assertThat(lamp.state().property("lit")).isEqualTo("true");
    assertThat(signals).isEmpty();
  }

  @Test
  void aPulseWithoutARemoteStillRestoresTheLamp() {
    BlockRef lamp = set(4, FakeBlockState.of("redstone_lamp").with("lit", "false"));

    wireless.pulseAt(bench.player, lamp, BlockFace.UP, bench.player.eyeLocation().position());
    bench.advance(2);
    String during = lamp.state().property("lit");
    bench.advance(40);

    assertThat(during).isEqualTo("true");
    assertThat(lamp.state().property("lit")).isEqualTo("false");
  }

  @Test
  void aPulseThePlatformCannotSignalStillDrivesTheLamp() {
    AdaptPorts.install(RedstonePort.class, new RedstonePort() {
      @Override
      public boolean available() {
        return true;
      }
    });
    BlockRef lamp = set(4, FakeBlockState.of("redstone_lamp").with("lit", "false"));

    wireless.pulseAt(bench.player, lamp, BlockFace.UP, bench.player.eyeLocation().position());
    bench.advance(2);
    String during = lamp.state().property("lit");
    bench.advance(40);

    assertThat(during).isEqualTo("true");
    assertThat(lamp.state().property("lit")).isEqualTo("false");
  }

  private void remote(BlockRef block) {
    wireless.triggerPulse(bench.player, BoundRedstoneTorch.withData(block.location(), BlockFace.UP));
  }

  private BlockRef set(int dy, BlockStateRef state) {
    bench.world.set(new BlockPos(4, Y + dy - 4, 4), state);
    return bench.world.blockAt(4, Y + dy - 4, 4);
  }
}
