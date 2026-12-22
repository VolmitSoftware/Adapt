package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoppedTimeTest {
  private static final double EPS = 1.0E-6D;

  private static StoppedTime.Floor flat(StoppedTime style, double radius, double height) {
    return style.floor(radius, (double dx, double dz) -> height);
  }

  @Test
  void stasisHangsSandTuftsAndAmethystPlates() {
    StoppedTime style = StoppedTime.STASIS;
    assertEquals(30, style.parts());
    for (int i = 0; i < style.parts(); i++) {
      Id material = style.material(i);
      assertEquals(Id.minecraft(i < StoppedTime.GRAINS ? "sand" : "amethyst_block"), material);
      assertFalse(material.path().contains("purpur"));
    }
  }

  @Test
  void grainsGrowWithTheirDistanceFromTheCentre() {
    StoppedTime style = StoppedTime.STASIS;
    for (double radius : new double[]{2, 7, 14}) {
      for (int i = 0; i < StoppedTime.GRAINS; i++) {
        Transform held = style.pose(i, radius, style.lock(), 0, StoppedTime.Floor.NONE);
        double distance = held.translation().length();
        double expected = 0.07D * Math.max(1.0D, Math.min(2.5D, distance / 4.0D));
        assertEquals(expected, held.scale().x(), EPS);
      }
    }
  }

  @Test
  void aTuftsGrainsHangTogether() {
    StoppedTime style = StoppedTime.STASIS;
    for (double radius : new double[]{1, 7, 20}) {
      for (int tuft = 0; tuft < StoppedTime.TUFTS; tuft++) {
        Vec3 centre = style.tuftCentre(tuft, radius);
        for (int grain = 0; grain < 3; grain++) {
          assertTrue(style.spot(tuft * 3 + grain, radius).distance(centre) <= 0.25D);
        }
      }
    }
  }

  @Test
  void lockedPiecesStayInsideTheFieldAndAboveTheFloor() {
    StoppedTime style = StoppedTime.STASIS;
    for (double radius : new double[]{3, 7, 12}) {
      for (double ground : new double[]{-1, -3, -8}) {
        StoppedTime.Floor floor = flat(style, radius, ground);
        for (int i = 0; i < style.parts(); i++) {
          Transform held = style.pose(i, radius, style.lock(), 0, floor);
          assertTrue(held.translation().length() <= radius + EPS);
          if (floor.present()) {
            assertTrue(held.translation().y() - StoppedTime.halfHeight(held) >= ground - EPS);
          }
        }
      }
    }
  }

  @Test
  void withoutAFloorNothingIsLifted() {
    StoppedTime style = StoppedTime.STASIS;
    assertFalse(flat(style, 7, -9).present());
    boolean below = false;
    for (int i = 0; i < style.parts(); i++) {
      Transform free = style.pose(i, 7, style.lock(), 0, StoppedTime.Floor.NONE);
      assertEquals(style.spot(i, 7), free.translation());
      below |= free.translation().y() < -0.5D;
    }
    assertTrue(below);
  }

  @Test
  void releasedPiecesFallToTheFloorAndStop() {
    StoppedTime style = StoppedTime.STASIS;
    StoppedTime.Floor floor = flat(style, 7, -1);
    for (int i = 0; i < style.parts(); i++) {
      double last = Double.MAX_VALUE;
      Transform held = style.pose(i, 7, style.lock(), 0, floor);
      for (int tick = 0; tick <= style.release(); tick++) {
        Transform pose = style.pose(i, 7, style.lock(), tick, floor);
        assertTrue(pose.translation().y() <= last + EPS);
        assertTrue(pose.translation().y() - StoppedTime.halfHeight(pose) >= -1 - EPS);
        last = pose.translation().y();
      }
      Transform end = style.pose(i, 7, style.lock(), style.release(), floor);
      assertEquals(-1.0D, end.translation().y(), 0.05D);
      assertTrue(end.scale().length() < 0.02D * held.scale().length());
    }
  }

  @Test
  void stoppedTimeHoldsThroughAnExtension() {
    for (StoppedTime style : StoppedTime.values()) {
      StoppedTime.Floor floor = flat(style, 6, -1);
      for (int i = 0; i < style.parts(); i++) {
        assertEquals(style.pose(i, 6, style.lock(), 0, floor), style.pose(i, 6, 2400, 0, floor));
      }
    }
  }

  @Test
  void frozenMomentIsAmethystNotIce() {
    StoppedTime style = StoppedTime.FROZEN;
    assertEquals(35, style.parts());
    for (int i = 0; i < style.parts(); i++) {
      assertEquals(Id.minecraft(i < StoppedTime.FISSURES ? "amethyst_block" : "sand"), style.material(i));
      int tint = style.tint(i);
      assertTrue((tint >> 16 & 0xFF) > (tint >> 8 & 0xFF), Integer.toHexString(tint));
    }
  }

  @Test
  void crystalsStandOnTheGroundKneeToChestHigh() {
    StoppedTime style = StoppedTime.FROZEN;
    for (double radius : new double[]{1.5, 4, 9}) {
      for (double ground : new double[]{-0.4, -1.2, -2.5}) {
        StoppedTime.Floor floor = flat(style, radius, ground);
        double limit = Math.min(StoppedTime.FISSURE_REACH, 0.6D * radius);
        for (int i = 0; i < StoppedTime.FISSURES; i++) {
          assertTrue(style.drawn(i, floor), "drawn " + i + " r" + radius + " g" + ground);
          Transform held = style.pose(i, radius, style.lock(), 0, floor);
          Vec3 at = held.translation();
          assertTrue(at.y() + StoppedTime.halfHeight(held) - ground <= StoppedTime.FISSURE_TALLEST + EPS, "top " + (at.y() + StoppedTime.halfHeight(held) - ground) + " part " + i);
          assertTrue(at.withY(0).length() <= limit + EPS, "reach " + at.withY(0).length() + " over " + limit);
          if (i % StoppedTime.SECTIONS == 0) {
            assertEquals(ground, at.y(), 0.06D, "seam " + i);
          }
        }
      }
    }
  }

  @Test
  void splitsRunningIntoAWallAreDropped() {
    StoppedTime style = StoppedTime.FROZEN;
    StoppedTime.Floor floor = style.floor(4, (double dx, double dz) -> dx > 0 ? 1.5D : -1.0D);
    boolean kept = false;
    boolean dropped = false;
    for (int split = 0; split < StoppedTime.SPLITS; split++) {
      Transform foot = style.pose(split * StoppedTime.SECTIONS, 4, style.lock(), 0, StoppedTime.Floor.NONE);
      boolean drawn = style.drawn(split * StoppedTime.SECTIONS, floor);
      assertEquals(foot.translation().x() <= 0, drawn);
      kept |= drawn;
      dropped |= !drawn;
    }
    assertTrue(kept);
    assertTrue(dropped);
  }

  @Test
  void withNoGroundNearNoCrystalsDrawButGrainsDo() {
    StoppedTime style = StoppedTime.FROZEN;
    for (StoppedTime.Floor floor : new StoppedTime.Floor[]{flat(style, 4, -3.5), style.floor(4, (double dx, double dz) -> Double.NaN)}) {
      assertFalse(floor.present());
      for (int i = 0; i < style.parts(); i++) {
        assertEquals(i >= StoppedTime.FISSURES, style.drawn(i, floor));
      }
    }
  }

  @Test
  void eachForkStartsAtTheCrystalsFoot() {
    StoppedTime style = StoppedTime.FROZEN;
    StoppedTime.Floor floor = flat(style, 4, -1);
    for (int i = 0; i < StoppedTime.FISSURES; i += StoppedTime.SECTIONS) {
      Transform seam = style.pose(i, 4, style.lock(), 0, floor);
      Vec3 foot = seam.translation().add(DisplayRig.rotate(seam.leftRotation(), Vec3.UP.multiply(seam.scale().y() / 2)));
      for (int branch : new int[]{1, 3}) {
        Transform limb = style.pose(i + branch, 4, style.lock(), 0, floor);
        Vec3 start = limb.translation().subtract(DisplayRig.rotate(limb.leftRotation(), Vec3.UP.multiply(limb.scale().y() / 2)));
        assertTrue(foot.distance(start) < 0.02D);
      }
    }
  }

  @Test
  void stasisSearchesTheGroundAsFarDownAsItsRadiusAndFrozenAsFarAsItsFloorReach() {
    assertEquals(3, StoppedTime.STASIS.groundReach(1.2D));
    assertEquals(7, StoppedTime.STASIS.groundReach(6.5D));
    assertEquals(12, StoppedTime.STASIS.groundReach(12.0D));
    assertEquals(3, StoppedTime.FROZEN.groundReach(12.0D));
  }
}
