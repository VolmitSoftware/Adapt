package art.arcane.adapt.content.golem.plinth;

import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PlinthMotionTest {
  private static final double EPSILON = 1.0E-6D;
  private static final int[] DURATIONS = {InfusionRecipes.MIN_DURATION_TICKS, 60, 100, 200};

  @Test
  void everyItemStartsAtItsRestingPose() {
    for (int duration : DURATIONS) {
      for (PlinthSlot slot : PlinthSlot.values()) {
        Transform start = PlinthMotion.pose(slot, PlinthMotion.share(slot, 0, duration), duration, 0D);
        assertThat(length(start.translation())).as("%s over %d", slot, duration).isCloseTo(0D, within(EPSILON));
        assertThat(start.scale().x()).isCloseTo(PlinthMotion.ITEM_SCALE, within(EPSILON));
      }
    }
  }

  @Test
  void pedestalItemsStartAndArriveAFewTicksApartAndTheLastArrivesAsTheRitualEnds() {
    for (int duration : DURATIONS) {
      int previous = -1;
      for (PlinthSlot slot : PlinthSlot.PEDESTALS) {
        int arrival = PlinthMotion.arrival(slot, duration);
        assertThat(arrival).isGreaterThan(previous);
        assertThat(PlinthMotion.share(slot, arrival, duration)).isEqualTo(1D);
        assertThat(PlinthMotion.share(slot, arrival - 1, duration)).isLessThan(1D);
        previous = arrival;
      }
      assertThat(previous).isEqualTo(duration);
      assertThat(PlinthMotion.share(PlinthSlot.NORTH, 1, duration)).isGreaterThan(PlinthMotion.share(PlinthSlot.WEST, 1, duration));
    }
    float pitch = 0F;
    for (PlinthSlot slot : PlinthSlot.PEDESTALS) {
      assertThat(PlinthMotion.arrivalPitch(slot)).isGreaterThan(pitch);
      pitch = PlinthMotion.arrivalPitch(slot);
    }
  }

  @Test
  void everyItemEndsAsASeedAtTheSameCorePoint() {
    for (int duration : DURATIONS) {
      Vec3 core = null;
      for (PlinthSlot slot : PlinthSlot.values()) {
        Transform seed = PlinthMotion.pose(slot, 1D, duration, 0D);
        Vec3 world = seed.translation().add(slot.dx(), InfusionVortex.ITEM_HEIGHT, slot.dz());
        if (core == null) {
          core = world;
        }
        assertThat(length(world.subtract(core))).as("%s over %d", slot, duration).isCloseTo(0D, within(1.0E-4D));
        assertThat(seed.scale().x()).isCloseTo(PlinthMotion.ITEM_SCALE * PlinthMotion.SEED_SHARE, within(EPSILON));
      }
      assertThat(core.y()).isCloseTo(InfusionVortex.CORE_HEIGHT, within(1.0E-4D));
    }
  }

  @Test
  void theSpiralMovesAndTurnsLittleEnoughPerPoseForTheClientToFollowIt() {
    for (int duration : DURATIONS) {
      for (PlinthSlot slot : PlinthSlot.values()) {
        Transform last = pose(slot, 0, duration);
        for (int tick = 2; tick <= duration; tick += 2) {
          Transform next = pose(slot, tick, duration);
          assertThat(length(next.translation().subtract(last.translation()))).as("%s at %d of %d", slot, tick, duration).isLessThan(0.75D);
          assertThat(turnBetween(last, next)).isLessThan(Math.PI / 2D);
          assertThat(next.scale().x()).isLessThanOrEqualTo(last.scale().x() + EPSILON);
          last = next;
        }
      }
    }
  }

  @Test
  void anAbortedItemTurnsBackFromWhereItStandsAndEndsAtRest() {
    for (int duration : DURATIONS) {
      for (int stop : new int[] {1, duration / 3, duration - 1, duration}) {
        for (PlinthSlot slot : PlinthSlot.values()) {
          double from = PlinthMotion.share(slot, stop, duration);
          Transform standing = pose(slot, stop, duration);
          double spin = PlinthMotion.spinOf(standing.leftRotation());
          int length = PlinthMotion.returnTicks(slot, from, duration);
          Transform first = PlinthMotion.homeward(slot, from, duration, spin, 0, 0, length);
          assertThat(length(first.translation().subtract(standing.translation()))).isCloseTo(0D, within(EPSILON));
          assertThat(first.scale().x()).isCloseTo(standing.scale().x(), within(EPSILON));
          Transform last = first;
          for (int tick = 2; tick <= length; tick += 2) {
            Transform next = PlinthMotion.homeward(slot, from, duration, spin, tick, 0, length);
            assertThat(turnBetween(last, next)).isLessThan(Math.PI / 2D);
            last = next;
          }
          Transform home = PlinthMotion.homeward(slot, from, duration, spin, length, 0, length);
          assertThat(length(home.translation())).isCloseTo(0D, within(EPSILON));
          assertThat(home.scale().x()).isCloseTo(PlinthMotion.ITEM_SCALE, within(EPSILON));
        }
      }
    }
  }

  @Test
  void aSeedTheResultReplacedGrowsBackBeforeItUnwinds() {
    int duration = 60;
    Transform start = PlinthMotion.homeward(PlinthSlot.EAST, 1D, duration, 0D, 0, PlinthMotion.REGROW_TICKS, 20);
    Transform regrown = PlinthMotion.homeward(PlinthSlot.EAST, 1D, duration, 0D, PlinthMotion.REGROW_TICKS, PlinthMotion.REGROW_TICKS, 20);
    assertThat(start.scale().x()).isZero();
    assertThat(regrown.scale().x()).isCloseTo(PlinthMotion.ITEM_SCALE * PlinthMotion.SEED_SHARE, within(EPSILON));
  }

  @Test
  void somethingShowsInTheCoreOnEveryTickOfTheBloomAndTheResultOvershootsThenSettles() {
    Transform seed = PlinthMotion.pose(PlinthSlot.CENTER, 1D, 60, 0D);
    double peak = 0D;
    for (int tick = 0; tick <= PlinthMotion.BLOOM_TICKS; tick++) {
      double seedSize = PlinthMotion.fading(seed, tick).scale().x();
      double resultSize = PlinthMotion.result(tick).scale().x();
      assertThat(Math.max(seedSize, resultSize)).as("tick %d", tick).isGreaterThan(0.04D);
      peak = Math.max(peak, resultSize);
    }
    assertThat(PlinthMotion.fading(seed, PlinthMotion.SEED_FADE_TICKS).scale().x()).isZero();
    assertThat(peak).isGreaterThan(PlinthMotion.ITEM_SCALE * 1.05D);
    assertThat(PlinthMotion.result(PlinthMotion.BLOOM_TICKS).scale().x()).isCloseTo(PlinthMotion.ITEM_SCALE, within(EPSILON));
    assertThat(PlinthMotion.withdrawn(PlinthMotion.result(20), PlinthMotion.REGROW_TICKS).scale().x()).isZero();
  }

  @Test
  void placedItemsGrowInPastFullSizeAndTakenItemsEaseOutToNothing() {
    assertThat(PlinthMotion.grow(0D, 0).scale().x()).isCloseTo(0D, within(EPSILON));
    double peak = 0D;
    for (int tick = 1; tick <= PlinthMotion.GROW_TICKS; tick++) {
      peak = Math.max(peak, PlinthMotion.grow(0D, tick).scale().x());
    }
    assertThat(peak).isGreaterThan(PlinthMotion.ITEM_SCALE);
    assertThat(PlinthMotion.grow(0D, PlinthMotion.GROW_TICKS).scale().x()).isCloseTo(PlinthMotion.ITEM_SCALE, within(EPSILON));
    Transform rest = PlinthMotion.rest(0D, 1D);
    assertThat(PlinthMotion.leave(rest, 0).scale().x()).isCloseTo(PlinthMotion.ITEM_SCALE, within(EPSILON));
    assertThat(PlinthMotion.leave(rest, PlinthMotion.LEAVE_TICKS).scale().x()).isZero();
    assertThat(PlinthMotion.leave(rest, PlinthMotion.LEAVE_TICKS).translation().y()).isGreaterThan(0D);
  }

  private static Transform pose(PlinthSlot slot, int tick, int duration) {
    double share = PlinthMotion.share(slot, tick, duration);
    return PlinthMotion.pose(slot, share, duration, PlinthMotion.spin(0D, tick, share));
  }

  private static double turnBetween(Transform a, Transform b) {
    double delta = Math.abs(PlinthMotion.spinOf(b.leftRotation()) - PlinthMotion.spinOf(a.leftRotation())) % (Math.PI * 2D);
    return Math.min(delta, (Math.PI * 2D) - delta);
  }

  private static double length(Vec3 v) {
    return Math.sqrt((v.x() * v.x()) + (v.y() * v.y()) + (v.z() * v.z()));
  }
}
