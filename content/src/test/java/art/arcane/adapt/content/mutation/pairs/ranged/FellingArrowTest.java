package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Axes, third ability: Felling Arrow knocks the top logs off a tree. */
class FellingArrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillAxes.class));
    archery = new Archery(bench);
    for (int y = 0; y < 5; y++) {
      bench.world.set(new BlockPos(0, SignatureBench.Y + y, 8), FakeBlockState.of("oak_log"));
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFullDrawIntoTheTrunkKnocksTheTopLogToYou() {
    bench.ability("ranged", "axes", AbilitySlot.THIRD, 1);

    archery.hitBlock(archery.loose(), new BlockPos(0, SignatureBench.Y + 1, 8), BlockFace.NORTH);

    assertThat(bench.world.blockAt(0, SignatureBench.Y + 4, 8).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, SignatureBench.Y + 3, 8).type()).isEqualTo(Id.minecraft("oak_log"));
    assertThat(bench.count(Id.minecraft("oak_log"))).isEqualTo(1);
  }

  @Test
  void theTopLevelKnocksThreeLogs() {
    bench.ability("ranged", "axes", AbilitySlot.THIRD, 3);

    archery.hitBlock(archery.loose(), new BlockPos(0, SignatureBench.Y + 1, 8), BlockFace.NORTH);

    assertThat(bench.count(Id.minecraft("oak_log"))).isEqualTo(3);
    assertThat(bench.world.blockAt(0, SignatureBench.Y + 1, 8).type()).isEqualTo(Id.minecraft("oak_log"));
  }

  @Test
  void aPlankIsNoTree() {
    bench.ability("ranged", "axes", AbilitySlot.THIRD, 3);
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 8), FakeBlockState.of("oak_planks"));

    archery.hitBlock(archery.loose(), new BlockPos(0, SignatureBench.Y + 1, 8), BlockFace.NORTH);

    assertThat(bench.count(Id.minecraft("oak_log"))).isZero();
  }
}
