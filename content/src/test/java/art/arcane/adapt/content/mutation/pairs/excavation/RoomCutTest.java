package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Excavation leading Architect, third ability: Room Cut carves a room into the wall in front of a sneaking stakes click. */
class RoomCutTest {
  private static final int Y = SignatureBench.Y;
  private static final Id BRICKS = Id.minecraft("stone_bricks");
  private static final Id LANTERN = Id.minecraft("lantern");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillArchitect.class));
    for (int x = -2; x <= 20; x++) {
      for (int z = -10; z <= 10; z++) {
        for (int y = Y - 6; y <= Y + 14; y++) {
          bench.world.set(x, y, z, y >= Y + 3 && x == 4 && z == 2 ? "dirt" : "stone");
        }
      }
    }
    for (int y = Y; y <= Y + 2; y++) {
      bench.world.set(0, y, 0, "air");
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private RoomCut learn(int level) {
    Ground.setUp(bench, "architect", AbilitySlot.THIRD, level, Map.of());
    bench.upgrade("excavation", Landshaper.class, 1);
    Stakes.hold(bench);
    RoomCut cut = bench.handler("excavation", "architect", AbilitySlot.THIRD, RoomCut.class);
    cut.getConfig().maxSkyLightAtFeet = 15;
    cut.getConfig().durabilityPerBlock = 0;
    return cut;
  }

  private PlayerInteractEvent wall() {
    bench.player.setSneaking(true);
    return Stakes.click(bench, bench.world.blockAt(1, Y, 0), BlockFace.WEST);
  }

  private int open(int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
    int air = 0;
    for (int x = minX; x <= maxX; x++) {
      for (int y = minY; y <= maxY; y++) {
        for (int z = minZ; z <= maxZ; z++) {
          air += bench.world.blockAt(x, y, z).isAir() ? 1 : 0;
        }
      }
    }
    return air;
  }

  private void lining() {
    bench.player.inventory().setOffHand(new FakeItem(BRICKS, 64));
    bench.player.inventory().setItem(9, new FakeItem(BRICKS, 64));
    bench.player.inventory().setItem(10, new FakeItem(BRICKS, 64));
    bench.player.inventory().setItem(11, new FakeItem(LANTERN, 8));
  }

  @Test
  void aRoomIsCutThroughStoneAndSoilToTheLevelSize() {
    RoomCut cut = learn(1);

    wall();
    bench.advance(120);

    assertThat(open(1, 7, Y, Y + 3, -3, 3)).isEqualTo(7 * 7 * 4);
    assertThat(bench.world.blockAt(8, Y, 0).isAir()).isFalse();
    assertThat(bench.world.blockAt(4, Y + 4, 0).isAir()).isFalse();
    assertThat(bench.count(Id.minecraft("stone"))).isEqualTo(7 * 7 * 4 - 1);
    assertThat(cut.side(1)).isEqualTo(7);
  }

  @Test
  void aHigherLevelCutsAWiderTallerRoom() {
    RoomCut cut = learn(3);
    bench.player.inventory().setItem(9, new FakeItem(Id.minecraft("stick"), 1));

    wall();
    bench.advance(400);

    assertThat(cut.side(3)).isEqualTo(15);
    assertThat(cut.height(3)).isEqualTo(6);
    assertThat(open(1, 15, Y, Y + 5, -7, 7)).isEqualTo(15 * 15 * 6);
  }

  @Test
  void aRoomBelowTheSurfaceOnlyAndAboveGroundIsRefused() {
    RoomCut cut = learn(1);
    cut.getConfig().maxSkyLightAtFeet = 0;

    PlayerInteractEvent click = wall();
    bench.advance(120);

    assertThat(click.isCancelled()).isFalse();
    assertThat(open(1, 7, Y, Y + 3, -3, 3)).isZero();
  }

  @Test
  void aRoomThatWouldBreachWaterIsRefusedAndNothingIsCut() {
    learn(1);
    bench.world.set(5, Y + 1, 1, "water");

    wall();
    bench.advance(120);

    assertThat(open(1, 7, Y, Y + 3, -3, 3)).isZero();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("break out"));
  }

  @Test
  void aRoomUnderOpenSkyIsRefused() {
    learn(1);
    for (int y = Y + 4; y <= Y + 14; y++) {
      bench.world.set(3, y, 0, "air");
    }

    wall();
    bench.advance(120);

    assertThat(open(1, 7, Y, Y + 3, -3, 3)).isZero();
  }

  @Test
  void aPlacedBlockInTheVolumeRefusesTheRoom() {
    learn(1);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenAnswer((org.mockito.invocation.InvocationOnMock call) -> {
        BlockRef block = call.getArgument(0);
        return block.x() == 3 && block.y() == Y && block.z() == 0;
      });
      wall();
      bench.advance(120);
    }

    assertThat(open(1, 7, Y, Y + 3, -3, 3)).isZero();
  }

  @Test
  void theLiningAndTheLightsArePaidFromTheInventory() {
    learn(1);
    lining();

    wall();
    bench.advance(200);

    assertThat(bench.world.blockAt(1, Y - 1, 0).type()).isEqualTo(BRICKS);
    assertThat(bench.world.blockAt(4, Y + 4, 0).type()).isEqualTo(BRICKS);
    assertThat(bench.world.blockAt(8, Y + 1, 0).type()).isEqualTo(BRICKS);
    assertThat(bench.world.blockAt(4, Y + 1, 4).type()).isEqualTo(BRICKS);
    assertThat(bench.count(BRICKS)).isEqualTo(192 - 182);
    assertThat(bench.count(LANTERN)).isEqualTo(7);
  }

  @Test
  void aFullPackPausesTheCutUntilThereIsRoom() {
    learn(1);
    for (int slot = 3; slot < 36; slot++) {
      bench.player.inventory().setItem(slot, new FakeItem(Id.minecraft("stick"), 64));
    }

    wall();
    bench.advance(150);

    assertThat(open(1, 7, Y, Y + 3, -3, 3)).isZero();
    assertThat(bench.world.items()).isEmpty();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Pack full"));

    for (int slot = 3; slot < 36; slot++) {
      bench.player.inventory().setItem(slot, FakeItem.empty());
    }
    bench.advance(100);

    assertThat(open(1, 7, Y, Y + 3, -3, 3)).isEqualTo(7 * 7 * 4);
  }

  @Test
  void aSecondClickDuringThePreviewCancelsTheCut() {
    learn(1);

    wall();
    bench.advance(20);
    wall();
    bench.advance(120);

    assertThat(open(1, 7, Y, Y + 3, -3, 3)).isZero();
  }
}
