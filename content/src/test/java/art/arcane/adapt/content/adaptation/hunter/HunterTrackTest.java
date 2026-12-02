package art.arcane.adapt.content.adaptation.hunter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HunterTrackTest {
  private static final HunterTrack.Rules RULES = new HunterTrack.Rules(1.0D, 1.25D, 0.6D, 3, 0.05D, 1.0D,
      27_000L, 2_000L, 0.25D);
  private static final double EPSILON = 1.0E-9D;

  private static HunterTrack trail(int length, long now) {
    HunterTrack track = new HunterTrack();
    for (int i = 0; i < length; i++) {
      assertTrue(track.drop(i, 64, 0, now, RULES));
    }
    return track;
  }

  @Test
  void followingDropsInOrderGrowsTheBonusPerDrop() {
    HunterTrack track = trail(10, 0L);
    assertFalse(track.follow(0, 64, 0, 100L, RULES));
    for (int i = 1; i <= 5; i++) {
      assertTrue(track.follow(i, 64, 0, 100L + i, RULES));
    }
    assertEquals(0.25D, track.bonus(200L, RULES), EPSILON);
  }

  @Test
  void bonusStopsAtTheCap() {
    HunterTrack track = trail(60, 0L);
    for (int i = 0; i < 60; i++) {
      track.follow(i, 64, 0, 100L + i, RULES);
    }
    assertEquals(1.0D, track.bonus(200L, RULES), EPSILON);
    assertEquals(2.0D, 1.0D + track.consume(200L, RULES), EPSILON);
  }

  @Test
  void bonusHoldsThroughGraceThenFades() {
    HunterTrack track = trail(10, 0L);
    for (int i = 0; i <= 8; i++) {
      track.follow(i, 64, 0, 1_000L, RULES);
    }
    assertEquals(0.4D, track.bonus(3_000L, RULES), EPSILON);
    assertEquals(0.15D, track.bonus(4_000L, RULES), EPSILON);
    assertEquals(0.0D, track.bonus(10_000L, RULES), EPSILON);
  }

  @Test
  void standingOnOneDropPaysNothing() {
    HunterTrack track = trail(1, 0L);
    track.follow(0, 64, 0, 10L, RULES);
    for (int i = 1; i < 30; i++) {
      double angle = i * 0.7D;
      track.drop(Math.cos(angle) * 1.1D, 64, Math.sin(angle) * 1.1D, i * 50L, RULES);
      assertFalse(track.follow(0, 64, 0, i * 50L + 1L, RULES));
    }
    assertEquals(0.0D, track.bonus(2_000L, RULES), EPSILON);
  }

  @Test
  void walkingBackOverReachedDropsPaysNothing() {
    HunterTrack track = trail(6, 0L);
    for (int i = 0; i < 6; i++) {
      track.follow(i, 64, 0, 10L + i, RULES);
    }
    double reached = track.bonus(20L, RULES);
    for (int i = 4; i >= 0; i--) {
      assertFalse(track.follow(i, 64, 0, 30L + i, RULES));
    }
    assertEquals(reached, track.bonus(40L, RULES), EPSILON);
  }

  @Test
  void skippingAheadPicksTheTrailUpWithoutPay() {
    HunterTrack track = trail(20, 0L);
    track.follow(0, 64, 0, 10L, RULES);
    track.follow(1, 64, 0, 11L, RULES);
    assertFalse(track.follow(12, 64, 0, 12L, RULES));
    assertTrue(track.follow(13, 64, 0, 13L, RULES));
    assertEquals(0.1D, track.bonus(20L, RULES), EPSILON);
  }

  @Test
  void aHitSpendsTheBonus() {
    HunterTrack track = trail(6, 0L);
    for (int i = 0; i < 6; i++) {
      track.follow(i, 64, 0, 10L + i, RULES);
    }
    assertEquals(0.25D, track.consume(20L, RULES), EPSILON);
    assertEquals(0.0D, track.bonus(21L, RULES), EPSILON);
  }

  @Test
  void expiredDropsCannotBeFollowed() {
    HunterTrack track = trail(5, 0L);
    track.follow(0, 64, 0, 10L, RULES);
    assertFalse(track.follow(1, 64, 0, 30_000L, RULES));
  }
}
