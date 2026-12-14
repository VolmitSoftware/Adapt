package art.arcane.adapt.content.golem.node;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class NodeRangePosesTest {
  private static final Vec3 OFFSET = new Vec3(-2D, -1D, -3D);
  private static final Vec3 SIZE = new Vec3(5D, 3D, 7D);
  private static final double FLOOR = 0D;

  @Test
  void noTierDrawsAFaceAcrossTheArea() {
    for (boolean pack : new boolean[]{true, false}) {
      for (boolean focused : new boolean[]{true, false}) {
        for (NodeRanges.Part part : NodeRanges.parts(pack, focused, true, OFFSET, SIZE, FLOOR)) {
          double[] bounds = part.look() == null ? blockBounds(part.pose()) : cardBounds(part.pose());
          double[] extent = {bounds[3] - bounds[0], bounds[4] - bounds[1], bounds[5] - bounds[2]};
          int large = 0;
          for (double span : extent) {
            large += span > NodeRanges.CURTAIN + 1e-6 ? 1 : 0;
          }
          assertThat(large).as(part.toString()).isLessThanOrEqualTo(1);
        }
      }
    }
  }

  @Test
  void everyPartStaysOnTheAreaFromItsGroundToItsRoof() {
    for (boolean pack : new boolean[]{true, false}) {
      for (NodeRanges.Part part : NodeRanges.parts(pack, true, true, OFFSET, SIZE, FLOOR)) {
        double[] bounds = part.look() == null ? blockBounds(part.pose()) : cardBounds(part.pose());
        assertThat(bounds[0]).isGreaterThanOrEqualTo(-2 - 0.1);
        assertThat(bounds[3]).isLessThanOrEqualTo(3 + 0.1);
        assertThat(bounds[2]).isGreaterThanOrEqualTo(-3 - 0.1);
        assertThat(bounds[5]).isLessThanOrEqualTo(4 + 0.1);
        assertThat(bounds[1]).isGreaterThanOrEqualTo(FLOOR - 1e-6);
        assertThat(bounds[4]).isLessThanOrEqualTo(2 + 0.05);
      }
    }
  }

  @Test
  void packCurtainsRiseABlockAndAHalfFromTheGroundAlongEachSide() {
    List<NodeRanges.Part> curtains = NodeRanges.parts(true, true, false, OFFSET, SIZE, FLOOR).stream()
        .filter((NodeRanges.Part part) -> part.look() == PackLook.RANGE_CURTAIN && part.fade() == 0).toList();
    assertThat(curtains).hasSize(4);
    assertBounds(cardBounds(curtains.get(0).pose()), -2, 0, -3, 3, 1.5, -3);
    assertBounds(cardBounds(curtains.get(1).pose()), 3, 0, -3, 3, 1.5, 4);
    Vec3 up = DisplayRig.rotate(curtains.get(0).pose().leftRotation(), new Vec3(0, 1, 0));
    assertThat(up.y()).isCloseTo(1, within(1e-5));
  }

  @Test
  void packEdgeCardsTileThePerimeterABlockEachWithTheirLineOnTheBoundary() {
    List<NodeRanges.Part> edges = NodeRanges.parts(true, true, false, OFFSET, SIZE, FLOOR).stream()
        .filter((NodeRanges.Part part) -> part.look() == PackLook.RANGE_EDGE).toList();
    assertThat(edges).hasSize(24);
    for (NodeRanges.Part edge : edges) {
      assertThat(edge.pose().scale().x()).isCloseTo(1, within(1e-9));
      Vec3 line = DisplayRig.rotate(edge.pose().leftRotation(), new Vec3(0, -0.5 * edge.pose().scale().y(), 0)).add(edge.pose().translation());
      boolean onBoundary = Math.abs(line.x() + 2) < 1e-5 || Math.abs(line.x() - 3) < 1e-5 || Math.abs(line.z() + 3) < 1e-5
          || Math.abs(line.z() - 4) < 1e-5;
      assertThat(onBoundary).isTrue();
    }
  }

  @Test
  void packCornersPutTheirLOnEachCornerOfTheArea() {
    List<NodeRanges.Part> corners = NodeRanges.parts(true, true, false, OFFSET, SIZE, FLOOR).stream()
        .filter((NodeRanges.Part part) -> part.look() == PackLook.RANGE_CORNER).toList();
    assertThat(corners).hasSize(4);
    double[][] expected = {{-2, -3}, {3, -3}, {3, 4}, {-2, 4}};
    for (int corner = 0; corner < 4; corner++) {
      Transform pose = corners.get(corner).pose();
      Vec3 elbow = DisplayRig.rotate(pose.leftRotation(), new Vec3(-0.5 * pose.scale().x(), -0.5 * pose.scale().y(), 0)).add(pose.translation());
      assertThat(elbow.x()).isCloseTo(expected[corner][0], within(1e-5));
      assertThat(elbow.z()).isCloseTo(expected[corner][1], within(1e-5));
    }
  }

  @Test
  void onlyTallAreasGetACurtainHangingFromTheRoof() {
    long low = NodeRanges.parts(true, true, false, OFFSET, SIZE, FLOOR).stream()
        .filter((NodeRanges.Part part) -> part.look() == PackLook.RANGE_CURTAIN).count();
    long tall = NodeRanges.parts(true, true, false, OFFSET, new Vec3(5, 8, 7), FLOOR).stream()
        .filter((NodeRanges.Part part) -> part.look() == PackLook.RANGE_CURTAIN).count();
    assertThat(tall - low).isEqualTo(4);
  }

  @Test
  void plainTicksMarkEveryInnerBlockBoundary() {
    int focused = NodeRanges.parts(false, true, false, OFFSET, SIZE, FLOOR).size();
    assertThat(focused).isEqualTo(4 + 8 + 2 * (4 + 6) + 4 + 4 + 1);
    int huge = NodeRanges.parts(false, true, false, OFFSET, new Vec3(40, 3, 40), FLOOR).size();
    assertThat(huge - (4 + 8 + 4 + 4 + 1)).isLessThanOrEqualTo(NodeRanges.MAX_PIECES);
  }

  @Test
  void theSweepRunsRoundThePerimeterOnTheGround() {
    NodeRanges.Outline outline = new NodeRanges.Outline(OFFSET, SIZE, FLOOR);
    assertThat(outline.perimeter()).isEqualTo(24);
    Vec3 start = outline.round(0);
    Vec3 corner = outline.round(5);
    Vec3 wrapped = outline.round(25);
    assertThat(start).isEqualTo(new Vec3(-2, FLOOR, -3));
    assertThat(corner).isEqualTo(new Vec3(3, FLOOR, -3));
    assertThat(wrapped).isEqualTo(new Vec3(-1, FLOOR, -3));
    assertThat(new NodeRanges.Outline(OFFSET, SIZE, 9).floor).isEqualTo(-1);
  }

  @Test
  void theBasisTurnsTheCardsAxesOntoTheGivenOnes() {
    Vec3[][] pairs = {
        {new Vec3(1, 0, 0), new Vec3(0, 0, 1)}, {new Vec3(0, 0, -1), new Vec3(1, 0, 0)},
        {new Vec3(0, 1, 0), new Vec3(-1, 0, 0)}, {new Vec3(-1, 0, 0), new Vec3(0, -1, 0)}};
    for (Vec3[] pair : pairs) {
      Quat turn = NodeRanges.basis(pair[0], pair[1]);
      assertClose(DisplayRig.rotate(turn, new Vec3(1, 0, 0)), pair[0]);
      assertClose(DisplayRig.rotate(turn, new Vec3(0, 1, 0)), pair[1]);
    }
  }

  private static void assertClose(Vec3 actual, Vec3 expected) {
    assertThat(actual.x()).isCloseTo(expected.x(), within(1e-5));
    assertThat(actual.y()).isCloseTo(expected.y(), within(1e-5));
    assertThat(actual.z()).isCloseTo(expected.z(), within(1e-5));
  }

  private static double[] blockBounds(Transform pose) {
    assertThat(pose.leftRotation()).isEqualTo(Quat.IDENTITY);
    Vec3 low = pose.translation();
    Vec3 high = low.add(pose.scale());
    return new double[]{low.x(), low.y(), low.z(), high.x(), high.y(), high.z()};
  }

  /** The world bounds of a pack card, a unit square in its own x-y plane centred on the display. */
  private static double[] cardBounds(Transform pose) {
    double[] bounds = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
    for (double x : new double[]{-0.5, 0.5}) {
      for (double y : new double[]{-0.5, 0.5}) {
        Vec3 scaled = new Vec3(x * pose.scale().x(), y * pose.scale().y(), 0);
        Vec3 at = DisplayRig.rotate(pose.leftRotation(), scaled).add(pose.translation());
        double[] point = {at.x(), at.y(), at.z()};
        for (int axis = 0; axis < 3; axis++) {
          bounds[axis] = Math.min(bounds[axis], point[axis]);
          bounds[axis + 3] = Math.max(bounds[axis + 3], point[axis]);
        }
      }
    }
    return bounds;
  }

  private static void assertBounds(double[] actual, double... expected) {
    for (int axis = 0; axis < 6; axis++) {
      assertThat(actual[axis]).as("bound " + axis).isCloseTo(expected[axis], within(1e-5));
    }
  }
}
