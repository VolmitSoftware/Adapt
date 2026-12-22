package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChoreographyTest {
  @Test
  void clockStopsInFlightAndReleasesFromTheSamePose() {
    for (double radius : new double[]{1, 4, 6, 12}) {
      for (int i = 0; i < TemporalFragments.PARTS; i++) {
        Transform locked = TemporalFragments.pose(i, radius, TemporalFragments.LOCK, 0);
        assertEquals(locked, TemporalFragments.pose(i, radius, 1000, 0));
        assertTrue(locked.translation().length() <= radius);
        Transform end = TemporalFragments.pose(i, radius, 1000, TemporalFragments.RELEASE);
        assertTrue(end.scale().length() < locked.scale().length() * 0.02);
        assertTrue(locked.translation().y() > 0);
        assertTrue(end.translation().y() < 0);
        if (i < TemporalFragments.HOURS) {
          assertTrue(locked.translation().length() > radius * .92);
        }
      }
    }
  }

  @Test
  void platesStayOnTheHingesWhileTheBodyGrowsAndRecoils() {
    for (int frame = 0; frame <= 60; frame++) {
      double progress = frame / 60D;
      for (int i = 0; i < AnimusAssembly.CORE; i += 2) {
        Transform strut = AnimusAssembly.pose(i, progress * 3, progress, progress, 0.2);
        Transform plate = AnimusAssembly.pose(i + 1, progress * 3, progress, progress, 0.2);
        Vec3 tip = DisplayRig.rotate(strut.leftRotation(), Vec3.UP.multiply(strut.scale().y() / 2));
        assertEquals(0, strut.translation().add(tip).distance(plate.translation()), 1E-6);
      }
    }
  }

  @Test
  void opposingRibsEmergeTogetherAndWithdraw() {
    for (int i = 0; i < BloodRibs.COUNT; i += 2) {
      Transform rib = BloodRibs.pose(i, 4, 12);
      Transform opposite = BloodRibs.pose(i + 1, 4, 12);
      assertTrue(rib.translation().withY(0).dot(opposite.translation().withY(0)) < 0);
      assertTrue(rib.scale().y() > 1);
      assertEquals(BloodRibs.pose(i, 4, 0).scale(), BloodRibs.pose(i, 4, 21).scale());
    }
  }
}
