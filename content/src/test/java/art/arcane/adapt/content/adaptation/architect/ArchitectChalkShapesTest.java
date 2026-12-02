package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Plan;
import art.arcane.adapt.content.item.ChalkWandItem.Plane;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Sphere and box guides and fills, and the distances the measuring tape and a finished guide read out. */
class ArchitectChalkShapesTest {
  private static final UUID WORLD = UUID.randomUUID();
  private static final Point ORIGIN = new Point(0, 64, 0);

  @Test
  void aSphereGuideIsItsCenterAndThreeGreatCirclesOfTheRoundedRadius() {
    List<Point> guide = ArchitectChalkGeometry.sphere(ORIGIN, new Point(3, 68, 0));

    assertThat(ArchitectChalkGeometry.sphereRadius(ORIGIN, new Point(3, 68, 0))).isEqualTo(5);
    assertThat(guide).contains(ORIGIN, new Point(5, 64, 0), new Point(0, 69, 0), new Point(0, 64, -5));
    assertThat(guide).doesNotHaveDuplicates();
    for (Point point : guide) {
      int onAxes = (point.x() == 0 ? 1 : 0) + (point.y() == 64 ? 1 : 0) + (point.z() == 0 ? 1 : 0);
      assertThat(onAxes).as(point.toString()).isGreaterThanOrEqualTo(1);
    }
  }

  @Test
  void aBoxGuideIsTheTwelveEdgesBetweenOppositeCorners() {
    List<Point> edges = ArchitectChalkGeometry.boxEdges(new Point(4, 70, 3), ORIGIN);

    assertThat(edges).doesNotHaveDuplicates();
    assertThat(edges).hasSize((4 * (5 + 7 + 4)) - 16);
    assertThat(edges).contains(new Point(0, 64, 0), new Point(4, 70, 3), new Point(2, 64, 0), new Point(4, 67, 0));
    assertThat(edges).doesNotContain(new Point(2, 67, 1), new Point(2, 64, 1));
  }

  @Test
  void aFlatBoxGuideIsARectangle() {
    List<Point> edges = ArchitectChalkGeometry.boxEdges(ORIGIN, new Point(3, 64, 2));

    assertThat(edges).hasSize(10).allMatch((Point point) -> point.y() == 64);
  }

  @Test
  void aSphereOutlineIsAWatertightOneBlockShellBuiltBottomUp() {
    List<Point> shell = ArchitectChalkFill.sphere(ORIGIN, new Point(4, 64, 0), ArchitectChalkFill.Shape.OUTLINE);
    List<Point> ball = ArchitectChalkFill.sphere(ORIGIN, new Point(4, 64, 0), ArchitectChalkFill.Shape.DISC);
    Set<Point> solid = new HashSet<>(ball);

    assertThat(shell).doesNotContain(ORIGIN).contains(new Point(4, 64, 0), new Point(0, 60, 0), new Point(0, 68, 0));
    assertThat(ball).contains(ORIGIN).hasSizeGreaterThan(shell.size());
    assertThat(solid).containsAll(shell);
    for (Point inner : ball) {
      if (!shell.contains(inner)) {
        assertThat(solid).contains(new Point(inner.x() + 1, inner.y(), inner.z()), new Point(inner.x() - 1, inner.y(), inner.z()),
            new Point(inner.x(), inner.y() + 1, inner.z()), new Point(inner.x(), inner.y() - 1, inner.z()),
            new Point(inner.x(), inner.y(), inner.z() + 1), new Point(inner.x(), inner.y(), inner.z() - 1));
      }
    }
    assertThat(shell.getFirst().y()).isEqualTo(60);
    assertThat(shell.getLast().y()).isEqualTo(68);
  }

  @Test
  void aSphereWallIsTheShellsUpperHalf() {
    List<Point> dome = ArchitectChalkFill.sphere(ORIGIN, new Point(4, 64, 0), ArchitectChalkFill.Shape.WALL);
    List<Point> shell = ArchitectChalkFill.sphere(ORIGIN, new Point(4, 64, 0), ArchitectChalkFill.Shape.OUTLINE);

    assertThat(dome).isNotEmpty().allMatch((Point point) -> point.y() >= 64);
    assertThat(shell).containsAll(dome);
  }

  @Test
  void aBoxFillsAsEdgesSolidOrFourSides() {
    Point far = new Point(3, 66, 2);
    Plan plan = new Plan(WORLD, List.of(ORIGIN, far), Plane.XZ);

    List<Point> edges = ArchitectChalkFill.fill(Mode.CUBE, plan, ArchitectChalkFill.Shape.OUTLINE, 4, 1, 64D);
    List<Point> solid = ArchitectChalkFill.fill(Mode.CUBE, plan, ArchitectChalkFill.Shape.DISC, 4, 1, 64D);
    List<Point> sides = ArchitectChalkFill.fill(Mode.CUBE, plan, ArchitectChalkFill.Shape.WALL, 4, 1, 64D);

    assertThat(edges).containsExactlyInAnyOrderElementsOf(ArchitectChalkGeometry.boxEdges(ORIGIN, far));
    assertThat(solid).hasSize(4 * 3 * 3).contains(new Point(1, 65, 1));
    assertThat(sides).hasSize((4 * 3 * 3) - (2 * 1 * 3)).doesNotContain(new Point(1, 65, 1)).contains(new Point(1, 65, 0));
    assertThat(solid.getFirst().y()).isEqualTo(64);
  }

  @Test
  void aFlatBoxWallRisesTheWallHeight() {
    Plan plan = new Plan(WORLD, List.of(ORIGIN, new Point(3, 64, 2)), Plane.XZ);

    List<Point> sides = ArchitectChalkFill.fill(Mode.CUBE, plan, ArchitectChalkFill.Shape.WALL, 3, 1, 64D);

    assertThat(sides).hasSize(10 * 3).contains(new Point(0, 66, 0)).doesNotContain(new Point(0, 67, 0), new Point(1, 64, 1));
  }

  @Test
  void spheresAndBoxesWalkTheEquatorAndTheFloorRectangle() {
    List<Point> equator = ArchitectChalkFill.path(Mode.SPHERE, new Plan(WORLD, List.of(ORIGIN, new Point(0, 67, 0)), Plane.XY), 64D);
    List<Point> floor = ArchitectChalkFill.path(Mode.CUBE, new Plan(WORLD, List.of(new Point(3, 66, 2), ORIGIN), Plane.XZ), 64D);

    assertThat(equator).isNotEmpty().allMatch((Point point) -> point.y() == 64)
        .containsExactlyInAnyOrderElementsOf(ArchitectChalkGeometry.circle(ORIGIN, 3, Plane.XZ));
    assertThat(floor).hasSize(10).allMatch((Point point) -> point.y() == 64).startsWith(ORIGIN);
  }

  @Test
  void theTapeMeasuresCenterToCenterAndCountsTheBoxBothCornersIncluded() {
    Point first = new Point(0, 64, 0);
    Point second = new Point(3, 68, 0);

    assertThat(ArchitectChalkMeasure.distance(first, second)).isEqualTo(5D);
    assertThat(ArchitectChalkMeasure.span(first, second)).containsExactly(4, 5, 1);
    assertThat(ArchitectChalkMeasure.volume(first, second)).isEqualTo(20L);
    assertThat(ArchitectChalkMeasure.volume(first, first)).isEqualTo(1L);
    assertThat(ArchitectChalkMeasure.decimal(Math.sqrt(2D))).isEqualTo("1.4");
  }

  @Test
  void aPolylineMeasuresSegmentBySegmentAndAnArcAlongItsCurve() {
    double polyline = ArchitectChalkMeasure.pathLength(List.of(ORIGIN, new Point(3, 64, 0), new Point(3, 64, 4)));
    double halfCircle = ArchitectChalkGeometry.arcLength(new Point(-5, 64, 0), new Point(0, 64, 5), new Point(5, 64, 0), 64D);
    double longWayRound = ArchitectChalkGeometry.arcLength(new Point(-5, 64, 0), new Point(0, 64, -5), new Point(5, 64, 0), 64D);

    assertThat(polyline).isEqualTo(7D);
    assertThat(halfCircle).isCloseTo(Math.PI * 5D, within(1.0E-6D));
    assertThat(longWayRound).isCloseTo(Math.PI * 5D, within(1.0E-6D));
    assertThat(ArchitectChalkGeometry.arcLength(ORIGIN, new Point(1, 64, 0), new Point(2, 64, 0), 64D)).isZero();
  }

  @Test
  void anUnfinishedGuideHasNoSize() {
    assertThat(ArchitectChalkMeasure.guide(Mode.LINE, new Plan(WORLD, List.of(ORIGIN), Plane.XZ), 64D)).isNull();
    assertThat(ArchitectChalkMeasure.guide(Mode.ARC, new Plan(WORLD, List.of(ORIGIN, new Point(1, 64, 1)), Plane.XZ), 64D)).isNull();
    assertThat(ArchitectChalkMeasure.guide(Mode.CUBE, new Plan(WORLD, List.of(ORIGIN, new Point(1, 64, 1)), Plane.XZ), 64D)).isNotNull();
  }
}
