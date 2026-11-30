package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Nether, third ability: Lava Reading finds the shortest crossing of a lava lake. */
class LavaReadingTest {
  private static final int Y = SignatureBench.Y - 1;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillNether.class));
    for (int x = -20; x <= 20; x++) {
      for (int z = 3; z <= 9; z++) {
        bench.world.set(new BlockPos(x, Y, z), FakeBlockState.of("lava"));
      }
      bench.world.set(new BlockPos(x, Y, 2), FakeBlockState.of("netherrack"));
      bench.world.set(new BlockPos(x, Y, 10), FakeBlockState.of("netherrack"));
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theShortestCrossingGoesStraightOver() {
    LavaReading.Crossing crossing = LavaReading.shortest(bench.world.blockAt(0, Y, 6), 16);

    assertThat(crossing).isNotNull();
    assertThat(crossing.blocks()).isEqualTo(7);
  }

  @Test
  void aShortReachCannotSeeTheFarShore() {
    assertThat(LavaReading.shortest(bench.world.blockAt(0, Y, 6), 2)).isNull();
  }

  @Test
  void theTopLevelReadsWiderLakes() {
    bench.ability("discovery", "nether", AbilitySlot.THIRD, 3);
    LavaReading reading = bench.handler("discovery", "nether", AbilitySlot.THIRD, LavaReading.class);

    assertThat(reading.reach(3)).isGreaterThan(reading.reach(1));
  }
}
