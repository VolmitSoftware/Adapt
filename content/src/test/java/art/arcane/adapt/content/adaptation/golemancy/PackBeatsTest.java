package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The statue's beats and the plate geometry they drive. */
class PackBeatsTest {
  private static final double EPSILON = 1.0E-9D;

  @Test
  void stasisOneSpreadsThePlatesOverTheChannelAndSlamsSixTicksAfterTheCommit() {
    PackBeats beats = PackBeats.channelled(30);

    assertThat(beats.arrivals()).containsExactly(6, 12, 18, 24);
    assertThat(beats.travel()).isEqualTo(5);
    assertThat(beats.commit()).isEqualTo(30);
    assertThat(beats.pulled()).isEqualTo(33);
    assertThat(beats.slam()).isEqualTo(36);
    assertThat(beats.swap()).isEqualTo(38);
    assertThat(beats.channelled()).isTrue();
  }

  @Test
  void aShortChannelNeverSqueezesTheGatherBelowItsMinimum() {
    PackBeats beats = PackBeats.channelled(4);

    assertThat(beats.commit()).isEqualTo(12);
    assertThat(beats.arrivals()).containsExactly(6, 6, 6, 6);
  }

  @Test
  void theInstantPackLandsPlatesOneTickApartAndSlamsAtTen() {
    PackBeats beats = PackBeats.instant();

    assertThat(beats.arrivals()).containsExactly(2, 3, 4, 5);
    assertThat(beats.arrivals()[3] + beats.travel()).isEqualTo(8);
    assertThat(beats.slam()).isEqualTo(10);
    assertThat(beats.channelled()).isFalse();
  }

  @Test
  void theGroundRingGrowsThenTurnsInToTheFootprint() {
    PackBeats beats = PackBeats.channelled(30);

    assertThat(beats.ring(0)).isCloseTo(0D, within(EPSILON));
    assertThat(beats.ring(4)).isCloseTo(0.9D, within(EPSILON));
    assertThat(beats.ring(30)).isCloseTo(0.55D, within(EPSILON));
    assertThat(beats.ring(36)).isCloseTo(0.5D, within(EPSILON));
    for (int tick = 5; tick < 30; tick++) {
      assertThat(beats.ring(tick)).isLessThanOrEqualTo(beats.ring(tick - 1) + EPSILON);
    }
  }

  @Test
  void aPlateComesInFromFarSettlesItsYawThenPullsOutAndSlamsFlushOnTheFace() {
    PackBeats beats = PackBeats.channelled(30);

    PackPlates.Slab before = PackPlates.gatherSide(beats, 0, 5, false);
    assertThat(before.out()).isEqualTo(PackPlates.FAR);
    assertThat(before.size()).isEqualTo(PackPlates.GONE);
    PackPlates.Slab landed = PackPlates.gatherSide(beats, 0, 11, false);
    assertThat(landed.out()).isCloseTo(PackPlates.GATHER, within(EPSILON));
    assertThat(landed.yaw()).isCloseTo(0D, within(EPSILON));
    assertThat(landed.size()).isEqualTo(1D);
    assertThat(PackPlates.gatherSide(beats, 0, 33, false).out()).isCloseTo(PackPlates.PULL, within(EPSILON));
    assertThat(PackPlates.gatherSide(beats, 0, 36, false).out()).isCloseTo(PackPlates.FACE, within(EPSILON));
    assertThat(PackPlates.gatherLid(beats, 20).lift()).isCloseTo(PackPlates.HOVER, within(EPSILON));
    assertThat(PackPlates.gatherLid(beats, 36).lift()).isCloseTo(PackPlates.TOP, within(EPSILON));
  }

  @Test
  void theOwnersPlateRisesOutOfTheGroundAtItsGatherDistanceAndJoinsTheSameSlam() {
    PackBeats beats = PackBeats.channelled(30);

    PackPlates.Slab buried = PackPlates.gatherSide(beats, 0, 5, true);
    assertThat(buried.out()).isEqualTo(PackPlates.GATHER);
    assertThat(buried.lift()).isEqualTo(-PackPlates.RISE_DEPTH);
    for (int tick = 6; tick <= 11; tick++) {
      PackPlates.Slab rising = PackPlates.gatherSide(beats, 0, tick, true);
      assertThat(rising.out()).isEqualTo(PackPlates.GATHER);
      assertThat(rising.lift()).isLessThanOrEqualTo(0D);
    }
    assertThat(PackPlates.gatherSide(beats, 0, 11, true).lift()).isCloseTo(0D, within(EPSILON));
    for (int tick = 11; tick <= 40; tick++) {
      assertThat(PackPlates.gatherSide(beats, 0, tick, true)).isEqualTo(PackPlates.gatherSide(beats, 0, tick, false));
    }
  }

  @Test
  void slammedPlatesAreExactlyTheCubesFaces() {
    PackPlates.Slab flush = new PackPlates.Slab(PackPlates.FACE, 0D, 0D, 0D, 1D);
    Transform south = PackPlates.side(0, flush);
    Vec3 corner = south.translation();

    assertThat(corner.z() + south.scale().z()).isCloseTo(PackPlates.FACE, within(1.0E-6D));
    assertThat(south.scale().x()).isCloseTo(1D, within(EPSILON));
    assertThat(south.scale().z()).isCloseTo(PackPlates.THICK, within(EPSILON));
    Transform lid = PackPlates.lid(new PackPlates.Slab(0D, PackPlates.TOP, 0D, 0D, 1D));
    assertThat(lid.translation().y() + lid.scale().y()).isCloseTo(PackPlates.TOP, within(1.0E-6D));
  }

  @Test
  void anAbortedPlateTipsOutAndShrinksAfterItsDelay() {
    PackPlates.Slab from = new PackPlates.Slab(PackPlates.GATHER, 0D, 0D, 0D, 1D);

    assertThat(PackPlates.abort(from, 2, 2)).isEqualTo(from);
    PackPlates.Slab gone = PackPlates.abort(from, 2, 2 + PackPlates.ABORT_TICKS);
    assertThat(gone.tip()).isCloseTo(PackPlates.ABORT_TIP, within(EPSILON));
    assertThat(gone.size()).isCloseTo(0D, within(EPSILON));
  }

  @Test
  void theCubeIsStampedLargeSquashesInTwoTicksAndSpringsBackToWholeBySettle() {
    assertThat(PackRite.settled(0)).isEqualTo(PackRite.STAMPED);
    Vec3 squashed = PackRite.settled(PackBeats.SQUASH);
    assertThat(squashed.y()).isCloseTo(0.86D, within(EPSILON));
    assertThat(squashed.x()).isCloseTo(1.07D, within(EPSILON));
    Vec3 settled = PackRite.settled(PackBeats.SETTLE);
    assertThat(settled.y()).isCloseTo(1D, within(EPSILON));
    double tallest = 0D;
    for (int tick = PackBeats.SQUASH; tick <= PackBeats.SETTLE; tick++) {
      tallest = Math.max(tallest, PackRite.settled(tick).y());
    }
    assertThat(tallest).isBetween(1D, 1.04D);
  }
}
