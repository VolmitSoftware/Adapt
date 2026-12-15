package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChoreographyTest {
  @Test
  void stoppedTimeHoldsThroughAnExtensionThenReleasesAlongDifferentPaths() {
    for (StoppedTime style : StoppedTime.values()) {
      for (double radius : new double[]{0.5, 3.5, 8}) {
        for (int i = 0; i < style.parts(); i++) {
          Transform held = style.pose(i, radius, style.lock(), 0);
          assertEquals(held, style.pose(i, radius, 2400, 0));
          assertTrue(held.translation().length() <= radius + 1E-6);
          assertTrue(held.translation().length() >= radius * 0.9);
          Transform end = style.pose(i, radius, style.lock(), style.release());
          assertTrue(end.scale().length() < 0.02 * held.scale().length());
          if (style == StoppedTime.FROZEN) {
            assertTrue(end.translation().y() < held.translation().y() - radius * 0.6);
          } else {
            assertTrue(end.translation().withY(0).length() > held.translation().withY(0).length());
          }
        }
      }
    }
  }

  @Test
  void eachFractureForkStartsAtTheFirstJoint() {
    StoppedTime style = StoppedTime.FROZEN;
    for (int i = 0; i < style.parts(); i += 5) {
      Transform foot = style.pose(i, 4, style.lock(), 0);
      Vec3 joint = foot.translation().add(DisplayRig.rotate(foot.leftRotation(), Vec3.UP.multiply(foot.scale().y() / 2)));
      for (int branch : new int[]{1, 3}) {
        Transform limb = style.pose(i + branch, 4, style.lock(), 0);
        Vec3 start = limb.translation().subtract(DisplayRig.rotate(limb.leftRotation(), Vec3.UP.multiply(limb.scale().y() / 2)));
        assertTrue(joint.distance(start) < 0.00001);
      }
    }
  }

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
