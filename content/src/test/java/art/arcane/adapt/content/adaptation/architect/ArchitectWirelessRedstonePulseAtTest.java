package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.world.RedstonePort;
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
import static org.assertj.core.api.Assertions.tuple;

/** A pulse sent straight at a component, with no remote: the path an arrow on a lever takes. */
class ArchitectWirelessRedstonePulseAtTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private ArchitectWirelessRedstone wireless;
  private final List<BlockRef> signals = new CopyOnWriteArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class));
    for (Adaptation<?> adaptation : bench.registry.getSkill("architect").getAdaptations()) {
      if (adaptation instanceof ArchitectWirelessRedstone found) {
        wireless = found;
        bench.profile.getData().getSkillLine("architect").setAdaptation(found, 1);
      }
    }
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
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(RedstonePort.class);
    bench.close();
  }

  @Test
  void aPulseAtALeverSignalsFromTheLever() {
    BlockRef lever = block(FakeBlockState.of("lever").with("powered", "false").with("face", "floor"));

    wireless.pulseAt(bench.player, lever, BlockFace.UP, bench.player.eyeLocation().position());
    bench.advance(2);

    assertThat(signals).extracting(BlockRef::x, BlockRef::y, BlockRef::z).containsExactly(tuple(4, SignatureBench.Y, 4));
    assertThat(bench.player.heardSounds()).contains(Sounds.BLOCK_NOTE_BLOCK_PLING);
  }

  @Test
  void aPulseAtAirFizzles() {
    BlockRef air = block(FakeBlockState.of("air"));

    wireless.pulseAt(bench.player, air, BlockFace.UP, bench.player.eyeLocation().position());
    bench.advance(2);

    assertThat(signals).isEmpty();
    assertThat(bench.player.heardSounds()).contains(Sounds.BLOCK_REDSTONE_TORCH_BURNOUT)
        .doesNotContain(Sounds.BLOCK_NOTE_BLOCK_PLING);
  }

  private BlockRef block(BlockStateRef state) {
    bench.world.set(new BlockPos(4, SignatureBench.Y, 4), state);
    return bench.world.blockAt(4, SignatureBench.Y, 4);
  }
}
