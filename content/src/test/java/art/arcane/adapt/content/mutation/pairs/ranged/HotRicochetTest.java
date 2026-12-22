package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Nether, second ability: Hot Ricochet bounces arrows off nether stone, burning. */
class HotRicochetTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;
  private static final BlockPos WALL = new BlockPos(0, SignatureBench.Y + 1, 6);

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillNether.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowOffNetherrackComesBackBurningAndSetsItsTargetAlight() {
    bench.ability("ranged", "nether", AbilitySlot.SECOND, 1);
    bench.world.set(WALL, FakeBlockState.of("netherrack"));
    FakeProjectile arrow = archery.loose();

    archery.hitBlock(arrow, WALL, BlockFace.NORTH);

    FakeProjectile bounced = flying(arrow);
    assertThat(bounced.velocity().z()).isLessThan(0D);
    archery.hit(bounced, zombie, 3D);
    assertThat(zombie.fireTicks()).isEqualTo(80);
  }

  @Test
  void theTopLevelBurnsLonger() {
    bench.ability("ranged", "nether", AbilitySlot.SECOND, 3);
    bench.world.set(WALL, FakeBlockState.of("magma_block"));
    FakeProjectile arrow = archery.loose();

    archery.hitBlock(arrow, WALL, BlockFace.NORTH);
    archery.hit(flying(arrow), zombie, 3D);

    assertThat(zombie.fireTicks()).isEqualTo(160);
  }

  @Test
  void stoneDoesNotBounce() {
    bench.ability("ranged", "nether", AbilitySlot.SECOND, 3);
    bench.world.set(WALL, FakeBlockState.of("stone"));
    FakeProjectile arrow = archery.loose();

    archery.hitBlock(arrow, WALL, BlockFace.NORTH);

    assertThat(arrow.isValid()).isTrue();
  }

  private FakeProjectile flying(FakeProjectile before) {
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof FakeProjectile arrow && arrow.isValid() && arrow != before) {
        return arrow;
      }
    }
    throw new AssertionError("no bounced arrow");
  }
}
