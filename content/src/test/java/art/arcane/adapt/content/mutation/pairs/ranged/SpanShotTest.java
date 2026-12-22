package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Architect, first ability: Span Shot lays a path of the off-hand block to where a sneaking shot lands. */
class SpanShotTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id STONE_BRICKS = Id.minecraft("stone_bricks");
  private static final Id STAIRS = Id.minecraft("stone_brick_stairs");
  private static final int GROUND = SignatureBench.Y - 1;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillArchitect.class));
    archery = new Archery(bench);
    bench.platform.items().occluding("stone_bricks");
    bench.world.set(new BlockPos(0, GROUND, 0), FakeBlockState.of("stone"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSneakShotWithABlockInTheOffHandLaysALineToTheLandingBlock() {
    learn(1);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    FakeProjectile arrow = shoot(true, new BlockPos(0, GROUND, 10), BlockFace.UP);
    bench.advance(20);

    for (int z = 1; z <= 9; z++) {
      assertThat(bench.world.blockAt(0, GROUND, z).type()).isEqualTo(STONE);
    }
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(55);
    assertThat(arrow.isValid()).isFalse();
  }

  @Test
  void aSteepLineIsLaidAsAStaircaseThatRisesOneBlockAColumn() {
    learn(1);
    bench.player.inventory().setOffHand(new FakeItem(STONE_BRICKS, 64));
    shoot(true, new BlockPos(0, GROUND + 12, 6), BlockFace.SOUTH);
    bench.advance(20);

    for (int z = 1; z <= 6; z++) {
      BlockRef step = bench.world.blockAt(0, GROUND + z, z);
      assertThat(step.type()).isEqualTo(STAIRS);
      assertThat(bench.world.blockAt(0, GROUND + z + 1, z).isAir()).isTrue();
    }
  }

  @Test
  void aGentleLineIsLaidAsFullBlocks() {
    learn(1);
    bench.player.inventory().setOffHand(new FakeItem(STONE_BRICKS, 64));
    shoot(true, new BlockPos(0, GROUND + 2, 12), BlockFace.UP);
    bench.advance(20);

    int laid = 0;
    for (int z = 1; z <= 11; z++) {
      for (int y = GROUND; y <= GROUND + 2; y++) {
        Id type = bench.world.blockAt(0, y, z).type();
        assertThat(type).isNotEqualTo(STAIRS);
        laid += type.equals(STONE_BRICKS) ? 1 : 0;
      }
    }
    assertThat(laid).isEqualTo(11);
  }

  @Test
  void theSpanStopsAtAClaimedBlock() {
    learn(1);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    Protector claim = Claims.refusingPlace((Loc at) -> at.blockZ() >= 5);
    AdaptApi.protection().register(claim);
    try {
      shoot(true, new BlockPos(0, GROUND, 10), BlockFace.UP);
      bench.advance(20);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    for (int z = 1; z <= 4; z++) {
      assertThat(bench.world.blockAt(0, GROUND, z).type()).isEqualTo(STONE);
    }
    for (int z = 5; z <= 9; z++) {
      assertThat(bench.world.blockAt(0, GROUND, z).isAir()).isTrue();
    }
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(60);
  }

  @Test
  void eachBlockIsPaidFromTheOffHandThenTheInventoryWhichRefillsTheOffHand() {
    learn(1);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 4));
    bench.player.inventory().setItem(9, new FakeItem(STONE, 20));
    shoot(true, new BlockPos(0, GROUND, 10), BlockFace.UP);
    bench.advance(20);

    assertThat(bench.world.blockAt(0, GROUND, 9).type()).isEqualTo(STONE);
    assertThat(bench.count(STONE)).isEqualTo(24 - 9);
    assertThat(bench.player.inventory().offHand().type()).isEqualTo(STONE);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(15);
  }

  @Test
  void theSpanIsCappedAtTwentyFourBlocksAtTheFirstLevel() {
    learn(1);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    shoot(true, new BlockPos(0, GROUND, 60), BlockFace.UP);
    bench.advance(40);

    assertThat(bench.world.blockAt(0, GROUND, 24).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(0, GROUND, 25).isAir()).isTrue();
  }

  @Test
  void aHigherLevelLaysALongerSpan() {
    learn(2);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    shoot(true, new BlockPos(0, GROUND, 60), BlockFace.UP);
    bench.advance(40);

    assertThat(bench.world.blockAt(0, GROUND, 40).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(0, GROUND, 41).isAir()).isTrue();
  }

  @Test
  void aShotWithoutSneakingBuildsNothing() {
    learn(3);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    FakeProjectile arrow = shoot(false, new BlockPos(0, GROUND, 10), BlockFace.UP);
    bench.advance(20);

    for (int z = 1; z <= 9; z++) {
      assertThat(bench.world.blockAt(0, GROUND, z).isAir()).isTrue();
    }
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(64);
    assertThat(arrow.isValid()).isTrue();
  }

  @Test
  void aShotWithoutABlockInTheOffHandBuildsNothing() {
    learn(3);
    FakeProjectile arrow = shoot(true, new BlockPos(0, GROUND, 10), BlockFace.UP);
    bench.advance(20);

    assertThat(bench.world.blockAt(0, GROUND, 1).isAir()).isTrue();
    assertThat(arrow.isValid()).isTrue();
  }

  private void learn(int level) {
    bench.ability("ranged", "architect", AbilitySlot.FIRST, level);
  }

  private FakeProjectile shoot(boolean sneaking, BlockPos target, BlockFace face) {
    bench.world.set(target, FakeBlockState.of("stone"));
    bench.player.setSneaking(sneaking);
    FakeProjectile arrow = archery.loose();
    archery.hitBlock(arrow, target, face);
    return arrow;
  }
}
