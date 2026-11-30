package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Pickaxe, second ability: Stone Recovery returns arrows that strike stone. */
class StoneRecoveryTest {
  private static final BlockPos WALL = new BlockPos(0, SignatureBench.Y + 1, 6);

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillPickaxes.class));
    archery = new Archery(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theTopLevelReturnsEveryArrowThatHitsStone() {
    bench.ability("ranged", "pickaxe", AbilitySlot.SECOND, 3);
    bench.world.set(WALL, FakeBlockState.of("stone"));

    FakeProjectile arrow = archery.loose();
    archery.hitBlock(arrow, WALL, BlockFace.NORTH);

    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(1);
    assertThat(arrow.isValid()).isFalse();
  }

  @Test
  void theFirstLevelReturnsOneArrowInThree() {
    bench.ability("ranged", "pickaxe", AbilitySlot.SECOND, 1);
    bench.world.set(WALL, FakeBlockState.of("andesite"));

    archery.hitBlock(archery.loose(), WALL, BlockFace.NORTH);
    archery.hitBlock(archery.loose(), WALL, BlockFace.NORTH);
    assertThat(bench.count(ArrowShots.ARROW)).isZero();
    archery.hitBlock(archery.loose(), WALL, BlockFace.NORTH);
    assertThat(bench.count(ArrowShots.ARROW)).isEqualTo(1);
  }

  @Test
  void anArrowThatCannotBePickedUpOrHitsWoodStays() {
    bench.ability("ranged", "pickaxe", AbilitySlot.SECOND, 3);
    bench.world.set(WALL, FakeBlockState.of("stone"));
    FakeProjectile creative = archery.loose();
    creative.setPickupRule(ArrowPickup.CREATIVE_ONLY);
    archery.hitBlock(creative, WALL, BlockFace.NORTH);

    bench.world.set(WALL, FakeBlockState.of("oak_planks"));
    FakeProjectile wooden = archery.loose();
    archery.hitBlock(wooden, WALL, BlockFace.NORTH);

    assertThat(bench.count(ArrowShots.ARROW)).isZero();
    assertThat(wooden.isValid()).isTrue();
  }
}
