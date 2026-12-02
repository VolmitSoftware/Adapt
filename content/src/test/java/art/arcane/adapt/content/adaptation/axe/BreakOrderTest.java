package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BreakOrderTest {
  private static final Function<BlockPos, BlockPos> SELF = (BlockPos pos) -> pos;

  @Test
  void aTrunkCracksFromTheCutUpward() {
    BlockPos origin = new BlockPos(0, 64, 0);
    List<BlockPos> trunk = List.of(new BlockPos(0, 68, 0), new BlockPos(1, 66, 0), new BlockPos(0, 65, 0),
        new BlockPos(0, 66, 0), new BlockPos(0, 67, 0));
    List<BlockPos> ordered = BreakOrder.bottomUp(trunk, SELF, origin);
    assertThat(ordered).containsExactly(new BlockPos(0, 65, 0), new BlockPos(0, 66, 0), new BlockPos(1, 66, 0),
        new BlockPos(0, 67, 0), new BlockPos(0, 68, 0));
  }

  @Test
  void leavesBreakInRingsAwayFromTheStruckBlock() {
    BlockPos origin = new BlockPos(0, 70, 0);
    List<BlockPos> leaves = List.of(new BlockPos(3, 70, 0), new BlockPos(1, 70, 0), new BlockPos(0, 70, 2));
    assertThat(BreakOrder.outward(leaves, SELF, origin))
        .containsExactly(new BlockPos(1, 70, 0), new BlockPos(0, 70, 2), new BlockPos(3, 70, 0));
  }

  @Test
  void aVeinBreaksAlongItsOwnShapeBeforeLooseBlocks() {
    BlockPos origin = new BlockPos(0, 10, 0);
    BlockPos first = new BlockPos(1, 10, 0);
    BlockPos second = new BlockPos(2, 11, 0);
    BlockPos third = new BlockPos(3, 12, 0);
    BlockPos loose = new BlockPos(0, 10, 2);
    List<BlockPos> vein = List.of(third, loose, second, first);
    assertThat(BreakOrder.connected(vein, SELF, origin)).containsExactly(first, second, third, loose);
  }

  @Test
  void theOriginLeadsAVeinWhenItIsListed() {
    BlockPos origin = new BlockPos(0, 10, 0);
    BlockPos next = new BlockPos(0, 11, 0);
    assertThat(BreakOrder.connected(List.of(next, origin), SELF, origin)).containsExactly(origin, next);
  }

  @Test
  void aBoreFaceOpensRingByRing() {
    BlockPos centre = new BlockPos(0, 20, 0);
    List<BlockPos> face = new ArrayList<>();
    for (int x = -2; x <= 2; x++) {
      for (int y = 18; y <= 22; y++) {
        if (x != 0 || y != 20) {
          face.add(new BlockPos(x, y, 0));
        }
      }
    }
    List<BlockPos> ordered = BreakOrder.spiral(face, SELF, centre);
    assertThat(ordered).hasSize(24);
    for (int index = 0; index < 8; index++) {
      BlockPos at = ordered.get(index);
      assertThat(Math.max(Math.abs(at.x()), Math.abs(at.y() - 20))).isEqualTo(1);
    }
    for (int index = 8; index < 24; index++) {
      BlockPos at = ordered.get(index);
      assertThat(Math.max(Math.abs(at.x()), Math.abs(at.y() - 20))).isEqualTo(2);
    }
    assertThat(ordered.get(0)).isEqualTo(new BlockPos(1, 20, 0));
  }

  @Test
  void thePaceFinishesAWaveInAboutTheTicksAsked() {
    assertThat(BreakOrder.pace(0, 8)).isEqualTo(1);
    assertThat(BreakOrder.pace(8, 8)).isEqualTo(1);
    assertThat(BreakOrder.pace(9, 8)).isEqualTo(2);
    assertThat(BreakOrder.pace(100, 10)).isEqualTo(10);
    assertThat(BreakOrder.pace(5, 0)).isEqualTo(5);
  }

  @Test
  void aPieceTipsAwayFromThePlayerOnTheGround() {
    Vec3 away = AxeFidelity.tipDirection(new Vec3(0D, 64D, 0D), new Vec3(3D, 70D, 4D));
    assertThat(away.y()).isZero();
    assertThat(away.x()).isCloseTo(0.6D, within(1.0E-9D));
    assertThat(away.z()).isCloseTo(0.8D, within(1.0E-9D));
    assertThat(AxeFidelity.tipDirection(new Vec3(1D, 2D, 3D), new Vec3(1D, 9D, 3D))).isEqualTo(new Vec3(1D, 0D, 0D));
  }

  @Test
  void aRippleReachesItsRadiusAtAboutTwoBlocksATick() {
    assertThat(AxeFidelity.shockTicks(0D)).isEqualTo(2);
    assertThat(AxeFidelity.shockTicks(4D)).isEqualTo(2);
    assertThat(AxeFidelity.shockTicks(9D)).isEqualTo(5);
  }
}
