package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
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

/** Ranged leading Excavation, first ability: Digging Shot digs out the soft ground an arrow strikes. */
class DiggingShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private static final BlockPos BANK = new BlockPos(0, SignatureBench.Y + 1, 8);

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillExcavation.class));
    archery = new Archery(bench);
    for (int x = -1; x <= 1; x++) {
      for (int y = 0; y <= 2; y++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y + y, 8), FakeBlockState.of("dirt"));
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowIntoDirtDigsJustThatBlockAtTheFirstLevel() {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 1);

    archery.hitBlock(archery.loose(), BANK, BlockFace.NORTH);

    assertThat(bench.world.blockAt(BANK).isAir()).isTrue();
    assertThat(bench.world.blockAt(1, SignatureBench.Y + 1, 8).type()).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void theTopLevelDigsFourNeighboursInThePlane() {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 3);

    archery.hitBlock(archery.loose(), BANK, BlockFace.NORTH);

    assertThat(bench.world.blockAt(1, SignatureBench.Y + 1, 8).isAir()).isTrue();
    assertThat(bench.world.blockAt(-1, SignatureBench.Y + 1, 8).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, SignatureBench.Y + 2, 8).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, SignatureBench.Y, 8).isAir()).isTrue();
    assertThat(bench.world.blockAt(1, SignatureBench.Y + 2, 8).type()).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void stoneIsNotDug() {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 3);
    bench.world.set(BANK, FakeBlockState.of("stone"));

    archery.hitBlock(archery.loose(), BANK, BlockFace.NORTH);

    assertThat(bench.world.blockAt(BANK).type()).isEqualTo(Id.minecraft("stone"));
  }
}
