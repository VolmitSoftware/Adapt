package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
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
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Architect, first ability: Bank Shot Walls bounces arrows off your own blocks at full speed. */
class BankShotWallsTest {
  private static final BlockPos WALL = new BlockPos(0, SignatureBench.Y + 1, 6);

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillArchitect.class));
    archery = new Archery(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowBouncesOffYourWallAtFullSpeedAndHitsHarder() {
    bench.ability("ranged", "architect", AbilitySlot.FIRST, 1);
    place(WALL);
    FakeProjectile arrow = archery.loose();

    archery.hitBlock(arrow, WALL, BlockFace.NORTH);

    assertThat(arrow.isValid()).isFalse();
    FakeProjectile bounced = flying(arrow);
    assertThat(bounced.velocity().z()).isCloseTo(-3D, within(1.0E-6D));
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 1.5D);
    assertThat(archery.hit(bounced, zombie, 4D).damage()).isEqualTo(5D);
  }

  @Test
  void theFirstLevelStopsAfterTwoBounces() {
    bench.ability("ranged", "architect", AbilitySlot.FIRST, 1);
    place(WALL);
    BlockPos back = new BlockPos(0, SignatureBench.Y + 1, -2);
    place(back);
    FakeProjectile first = archery.loose();

    archery.hitBlock(first, WALL, BlockFace.NORTH);
    FakeProjectile second = flying(first);
    archery.hitBlock(second, back, BlockFace.SOUTH);
    FakeProjectile third = flying(second);
    archery.hitBlock(third, WALL, BlockFace.NORTH);

    assertThat(third.isValid()).isTrue();
  }

  @Test
  void aWallSomeoneElseBuiltStopsTheArrow() {
    bench.ability("ranged", "architect", AbilitySlot.FIRST, 3);
    bench.world.set(WALL, FakeBlockState.of("stone"));
    FakeProjectile arrow = archery.loose();

    archery.hitBlock(arrow, WALL, BlockFace.NORTH);

    assertThat(arrow.isValid()).isTrue();
  }

  private void place(BlockPos pos) {
    bench.world.set(pos, FakeBlockState.of("stone"));
    bench.adapt.post(new BlockPlaceEvent(bench.player, bench.world.blockAt(pos), FakeBlockState.of("air"), null,
        new FakeItem(Id.minecraft("stone"), 1), Hand.MAIN_HAND));
  }

  private FakeProjectile flying(FakeProjectile before) {
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof FakeProjectile arrow && arrow.isValid() && arrow != before && arrow.velocity().lengthSquared() > 0D) {
        return arrow;
      }
    }
    throw new AssertionError("no bounced arrow");
  }
}
