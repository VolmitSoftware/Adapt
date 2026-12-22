package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.architect.BrickbatHits;
import art.arcane.adapt.content.mutation.pairs.architect.WandFace;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ArchitectPlacementHooksTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;
  private SignatureBench bench;
  private ArchitectPlacement wand;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class));
    for (Adaptation<?> adaptation : bench.registry.getSkill("architect").getAdaptations()) {
      if (adaptation instanceof ArchitectPlacement found) {
        wand = found;
        bench.profile.getData().getSkillLine("architect").setAdaptation(found, 1);
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void onlyFullOccludingBlocksArePlaceable() {
    assertThat(ArchitectPlacement.placeable(FakeItem.of("stone"))).isTrue();
    assertThat(ArchitectPlacement.placeable(FakeItem.of("glass"))).isFalse();
    assertThat(ArchitectPlacement.placeable(FakeItem.empty())).isFalse();
  }

  @Test
  void faceCellsAreTheOpenSpotsInFrontOfMatchingBlocksUpToTheCap() {
    for (int x = 0; x <= 2; x++) {
      for (int y = Y - 1; y <= Y + 1; y++) {
        bench.world.set(new BlockPos(x, y, 3), FakeBlockState.of("stone"));
      }
    }
    bench.world.set(new BlockPos(0, Y, 2), FakeBlockState.of("dirt"));

    List<BlockRef> cells = wand.faceCells(bench.player, bench.world.blockAt(1, Y, 3), BlockFace.NORTH, STONE, 64);

    assertThat(cells).isNotEmpty().allMatch((BlockRef cell) -> cell.z() == 2 && cell.isAir());
    assertThat(cells).noneMatch((BlockRef cell) -> cell.x() == 0 && cell.y() == Y);
    assertThat(wand.faceCells(bench.player, bench.world.blockAt(1, Y, 3), BlockFace.NORTH, STONE, 2)).hasSize(2);
    assertThat(wand.faceCells(bench.player, bench.world.blockAt(1, Y, 3), BlockFace.NORTH, Id.minecraft("dirt"), 64)).isEmpty();
  }

  @Test
  void placeLaysOnePaidBlockIntoAnOpenSpot() {
    FakeItem held = FakeItem.of("stone");
    held.setAmount(2);
    bench.player.holding(held);
    BlockRef spot = bench.world.blockAt(2, Y, 2);

    assertThat(wand.place(bench.player, spot, FakeItem.of("stone"))).isTrue();

    assertThat(spot.type()).isEqualTo(STONE);
    assertThat(bench.count(STONE)).isEqualTo(1);
    assertThat(wand.place(bench.player, spot, FakeItem.of("stone"))).isFalse();
  }

  @Test
  void placeRefusesWhenNothingPaysForIt() {
    BlockRef spot = bench.world.blockAt(2, Y, 2);

    assertThat(wand.place(bench.player, spot, FakeItem.of("stone"))).isFalse();
    assertThat(spot.isAir()).isTrue();
  }

  @Test
  void planExtendersAddCellsBesideTheFacesOwn() {
    BlockRef source = bench.world.blockAt(1, Y, 3);
    BlockRef extra = bench.world.blockAt(1, Y, 1);
    Map<BlockRef, BlockFace> sources = new LinkedHashMap<>();
    sources.put(source, BlockFace.NORTH);
    Subscription extender = ArchitectPlacement.extendPlan(Id.adapt("test/extend"),
        (PlayerRef player, BlockRef cell, BlockFace face) -> List.of(cell.relative(face), extra));

    assertThat(ArchitectPlacement.extraCells(bench.player, sources)).containsExactly(extra);
    extender.cancel();
    assertThat(ArchitectPlacement.extraCells(bench.player, sources)).isEmpty();
  }

  @Test
  void stairsFaceTheTravelWhenClimbingAndAwayWhenDescending() {
    Id stairs = Id.minecraft("stone_stairs");
    assertThat(ArchitectSmartShape.stairFacing(stairs, new Vec3(1D, 0.4D, 0.2D), true)
        .property("facing")).isEqualTo("east");
    assertThat(ArchitectSmartShape.stairFacing(stairs, new Vec3(0D, 0D, -2D), false)
        .property("facing")).isEqualTo("south");
    assertThat(ArchitectSmartShape.stairFacing(stairs, new Vec3(0D, 1D, 0D), true)
        .property("facing")).isNull();
  }

  @Test
  void rotateDataTurnsAFacingBlockClockwise() {
    ArchitectSmartShape.Rotation turned = ArchitectSmartShape.rotateData(FakeBlockState.of("furnace").with("facing", "north"));

    assertThat(turned.state().property("facing")).isEqualTo("east");
  }

  @Test
  void aPatternCopyLeavesOutSkippedBlocks() {
    bench.world.set(new BlockPos(0, Y, 0), FakeBlockState.of("stone"));
    bench.world.set(new BlockPos(1, Y, 0), FakeBlockState.of("stone"));

    ArchitectPattern whole = ArchitectPattern.copy(bench.world, 0, Y, 0, 1, Y, 0);
    ArchitectPattern skipped = ArchitectPattern.copy(bench.world, 0, Y, 0, 1, Y, 0, (BlockRef block) -> block.x() == 1,
        (Id type) -> false);
    ArchitectPattern none = ArchitectPattern.copy(bench.world, 0, Y, 0, 1, Y, 0, (BlockRef block) -> true,
        (Id type) -> false);

    assertThat(whole.count()).isEqualTo(2);
    assertThat(skipped.count()).isEqualTo(1);
    assertThat(none).isNull();
  }

  @Test
  void aPatternCopyKeepsLivingBlocksItIsToldToAtAgeZero() {
    bench.world.set(new BlockPos(0, Y, 0), FakeBlockState.of("wheat").with("age", "7"));
    Id wheat = Id.minecraft("wheat");

    ArchitectPattern plain = ArchitectPattern.copy(bench.world, 0, Y, 0, 0, Y, 0);
    ArchitectPattern living = ArchitectPattern.copy(bench.world, 0, Y, 0, 0, Y, 0, (BlockRef block) -> false,
        (Id type) -> type.equals(wheat));

    assertThat(plain).isNull();
    assertThat(living.count()).isEqualTo(1);
    assertThat(living.placements(bench.world.blockAt(5, Y, 5), 0, false).getFirst().state().property("age"))
        .isEqualTo("0");
  }

  @Test
  void aTwoBlockPiecePartnersItsLowerOrFootHalf() {
    BlockRef at = bench.world.blockAt(3, Y, 3);
    ArchitectPattern.Placement door = new ArchitectPattern.Placement(at,
        new FakeBlockState(Id.minecraft("oak_door"), Map.of("half", "lower", "facing", "east")));
    ArchitectPattern.Placement bed = new ArchitectPattern.Placement(at,
        new FakeBlockState(Id.minecraft("red_bed"), Map.of("part", "foot", "facing", "east")));

    ArchitectPattern.Placement upper = ArchitectPattern.partner(door);
    ArchitectPattern.Placement head = ArchitectPattern.partner(bed);

    assertThat(upper).isNotNull();
    assertThat(upper.block()).isEqualTo(bench.world.blockAt(3, Y + 1, 3));
    assertThat(upper.state().property("half")).isEqualTo("upper");
    assertThat(head).isNotNull();
    assertThat(head.block()).isEqualTo(bench.world.blockAt(4, Y, 3));
    assertThat(head.state().property("part")).isEqualTo("head");
    assertThat(ArchitectPattern.partner(new ArchitectPattern.Placement(at, FakeBlockState.of("stone")))).isNull();
  }

  @Test
  void wandFaceAroundTakesMatchingBlocksInTheFacePlaneUpToTheMost() {
    for (int x = -1; x <= 1; x++) {
      for (int z = -1; z <= 1; z++) {
        bench.world.set(new BlockPos(20 + x, Y, 20 + z), FakeBlockState.of("stone"));
      }
    }
    BlockRef center = bench.world.blockAt(20, Y, 20);

    List<BlockRef> face = WandFace.around(center, BlockFace.UP, 1, 64, WandFace.sameType(Id.minecraft("stone")));

    assertThat(face).hasSize(9).allMatch((BlockRef block) -> block.y() == Y);
    assertThat(WandFace.around(center, BlockFace.UP, 1, 4, WandFace.sameType(Id.minecraft("stone")))).hasSize(4);
    assertThat(WandFace.around(center, BlockFace.UP, 1, 0, WandFace.sameType(Id.minecraft("stone")))).isEmpty();
  }

  @Test
  void aCarriesMotionRuleMakesThrowsCarryTheThrowersMotion() {
    Id key = Id.adapt("test/carries");
    assertThat(BrickbatHits.carried(bench.player)).isFalse();
    BrickbatHits.carriesMotion(key, (PlayerRef player) -> player.uuid().equals(bench.player.uuid()));
    try {
      assertThat(BrickbatHits.carried(bench.player)).isTrue();
    } finally {
      BrickbatHits.carriesMotion(key, (PlayerRef player) -> false);
    }
    assertThat(BrickbatHits.carried(bench.player)).isFalse();
  }

  @Test
  void widenLaysARoadAcrossTheDirectionOfTravel() {
    List<ChalkWandItem.Point> path = List.of(new ChalkWandItem.Point(0, Y, 0), new ChalkWandItem.Point(1, Y, 0),
        new ChalkWandItem.Point(2, Y + 1, 0));

    List<ChalkWandItem.Point> road = ArchitectChalkFill.widen(path, 3);

    assertThat(road).hasSize(9)
        .contains(new ChalkWandItem.Point(0, Y, 1), new ChalkWandItem.Point(0, Y, -1),
            new ChalkWandItem.Point(2, Y + 1, 1), new ChalkWandItem.Point(2, Y + 1, -1));
    assertThat(ArchitectChalkFill.widen(path, 1)).isEqualTo(path);
    List<ChalkWandItem.Point> diagonal = ArchitectChalkFill.widen(List.of(new ChalkWandItem.Point(0, Y, 0),
        new ChalkWandItem.Point(1, Y, 1), new ChalkWandItem.Point(2, Y, 2)), 3);
    assertThat(diagonal).contains(new ChalkWandItem.Point(0, Y, 1), new ChalkWandItem.Point(1, Y, 0));
  }
}
