package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Ranged leading Discovery, third ability: Brush Shot brushes out the nearest suspicious block around an arrow in soft ground. */
class BrushShotTest {
  private static final BlockPos SAND = new BlockPos(0, SignatureBench.Y, 8);

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillDiscovery.class));
    archery = new Archery(bench);
    bench.world.set(SAND, FakeBlockState.of("suspicious_sand"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowBrushesTheSandOutAndBringsTheFind() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 1);
    int before = carried();

    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    assertThat(bench.world.blockAt(SAND).type()).isEqualTo(Id.minecraft("sand"));
    assertThat(carried()).isGreaterThan(before);
  }

  @Test
  void anArrowInSandBrushesTheSuspiciousBlockBuriedBelow() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 1);
    BlockPos buried = SAND.relative(BlockFace.DOWN, 1);
    bench.world.set(SAND, FakeBlockState.of("sand"));
    bench.world.set(buried, FakeBlockState.of("suspicious_sand"));
    int before = carried();

    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    assertThat(bench.world.blockAt(buried).type()).isEqualTo(Id.minecraft("sand"));
    assertThat(carried()).isGreaterThan(before);
  }

  @Test
  void anArrowInDirtFindsBuriedGravelToo() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 1);
    BlockPos buried = new BlockPos(SAND.x() + 2, SAND.y() - 1, SAND.z());
    bench.world.set(SAND, FakeBlockState.of("dirt"));
    bench.world.set(buried, FakeBlockState.of("suspicious_gravel"));

    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    assertThat(bench.world.blockAt(buried).type()).isEqualTo(Id.minecraft("gravel"));
  }

  @Test
  void theNearestOfTwoBuriedBlocksIsBrushed() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 3);
    BlockPos near = SAND.relative(BlockFace.DOWN, 1);
    BlockPos far = new BlockPos(SAND.x() + 3, SAND.y() - 1, SAND.z());
    bench.world.set(SAND, FakeBlockState.of("sand"));
    bench.world.set(near, FakeBlockState.of("suspicious_sand"));
    bench.world.set(far, FakeBlockState.of("suspicious_sand"));

    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    assertThat(bench.world.blockAt(near).type()).isEqualTo(Id.minecraft("sand"));
    assertThat(bench.world.blockAt(far).type()).isEqualTo(Id.minecraft("suspicious_sand"));
  }

  @Test
  void aBuriedBlockBeyondTheLevelRadiusIsLeftAlone() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 1);
    BlockPos buried = new BlockPos(SAND.x(), SAND.y() - 1, SAND.z() + 4);
    bench.world.set(SAND, FakeBlockState.of("sand"));
    bench.world.set(buried, FakeBlockState.of("suspicious_sand"));
    int before = carried();

    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    assertThat(bench.world.blockAt(buried).type()).isEqualTo(Id.minecraft("suspicious_sand"));
    assertThat(carried()).isEqualTo(before);
  }

  @Test
  void aPlacedSuspiciousBlockIsSkipped() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 3);
    BlockPos buried = SAND.relative(BlockFace.DOWN, 1);
    bench.world.set(SAND, FakeBlockState.of("sand"));
    bench.world.set(buried, FakeBlockState.of("suspicious_sand"));
    int before = carried();

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenAnswer((InvocationOnMock invocation) -> {
        BlockRef block = invocation.getArgument(0);
        return block.x() == buried.x() && block.y() == buried.y() && block.z() == buried.z();
      });
      archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);
    }

    assertThat(bench.world.blockAt(buried).type()).isEqualTo(Id.minecraft("suspicious_sand"));
    assertThat(carried()).isEqualTo(before);
  }

  @Test
  void anArrowInPlainSandWithNothingBuriedStartsNoCooldown() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 1);
    bench.world.set(SAND, FakeBlockState.of("sand"));
    int before = carried();
    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);
    assertThat(carried()).isEqualTo(before);
    BlockPos buried = SAND.relative(BlockFace.DOWN, 1);
    bench.world.set(buried, FakeBlockState.of("suspicious_sand"));

    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    assertThat(bench.world.blockAt(buried).type()).isEqualTo(Id.minecraft("sand"));
  }

  @Test
  void theCooldownStopsASecondBrush() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 1);
    BlockPos second = SAND.relative(BlockFace.DOWN, 1);
    bench.world.set(second, FakeBlockState.of("suspicious_sand"));
    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    assertThat(bench.world.blockAt(second).type()).isEqualTo(Id.minecraft("suspicious_sand"));
  }

  @Test
  void suspiciousGravelTurnsToGravel() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 3);
    bench.world.set(SAND, FakeBlockState.of("suspicious_gravel"));

    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    assertThat(bench.world.blockAt(SAND).type()).isEqualTo(Id.minecraft("gravel"));
  }

  @Test
  void anArrowIntoStoneBrushesNothing() {
    bench.ability("ranged", "discovery", AbilitySlot.THIRD, 3);
    BlockPos buried = SAND.relative(BlockFace.DOWN, 1);
    bench.world.set(SAND, FakeBlockState.of("stone"));
    bench.world.set(buried, FakeBlockState.of("suspicious_sand"));

    archery.hitBlock(archery.loose(), SAND, BlockFace.NORTH);

    assertThat(bench.world.blockAt(buried).type()).isEqualTo(Id.minecraft("suspicious_sand"));
  }

  private int carried() {
    int items = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      items += item == null || item.isEmpty() ? 0 : item.amount();
    }
    return items;
  }
}
