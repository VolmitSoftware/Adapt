package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Excavation, second ability: Soft Landing Recovery returns arrows stuck in soft ground. */
class SoftLandingRecoveryTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillExcavation.class));
    archery = new Archery(bench);

  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowInSandComesBack() {
    bench.ability("ranged", "excavation", AbilitySlot.SECOND, 1);
    BlockPos sand = new BlockPos(0, SignatureBench.Y - 1, 10);
    bench.world.set(sand, FakeBlockState.of("sand"));
    FakeProjectile arrow = archery.loose();

    archery.hitBlock(arrow, sand, BlockFace.UP);

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(1);
    assertThat(arrow.isValid()).isFalse();
  }

  @Test
  void anArrowBeyondTheFirstLevelsReachStaysButTheTopLevelBringsIt() {
    BlockPos far = new BlockPos(0, SignatureBench.Y - 1, 30);
    bench.world.set(far, FakeBlockState.of("gravel"));
    bench.ability("ranged", "excavation", AbilitySlot.SECOND, 1);
    archery.hitBlock(archery.loose(), far, BlockFace.UP);
    assertThat(bench.count(ArrowShots.ARROW)).isZero();

    bench.kit.learn("ranged", "excavation", AbilitySlot.SECOND, 3);
    archery.hitBlock(archery.loose(), far, BlockFace.UP);
    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(1);
  }

  @Test
  void anArrowInStoneStays() {
    bench.ability("ranged", "excavation", AbilitySlot.SECOND, 3);
    BlockPos stone = new BlockPos(0, SignatureBench.Y - 1, 10);
    bench.world.set(stone, FakeBlockState.of("stone"));
    FakeProjectile arrow = archery.loose();

    archery.hitBlock(arrow, stone, BlockFace.UP);

    assertThat(arrow.isValid()).isTrue();
  }
}
