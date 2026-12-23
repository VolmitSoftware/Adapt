package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Kinetics, third ability: Coiled Gut stores what Iron Stomach absorbs and a mace or spear hit lets it go. */
class CoiledGutTest {
  private static final double SWING = 8D;

  @TempDir
  Path data;

  private HerbalismKineticsBench pair;
  private FakeLiving brute;
  private FakeLiving target;

  @BeforeEach
  void start() {
    pair = new HerbalismKineticsBench(data);
    pair.mace();
    brute = pair.zombie(0.5D, -2D);
    target = pair.zombie(0.5D, 2D);
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  @Test
  void absorbedDamageIsStoredAndTheNextMaceHitReleasesItsShare() {
    CoiledGut gut = pair.learn(AbilitySlot.THIRD, 1, CoiledGut.class);
    // The spy opens first: instrumenting Fx can take longer than the store's window.
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      double absorbed = take(6D) + take(6D);
      assertThat(absorbed).isGreaterThan(0D);

      EntityDamageByEntityEvent hit = pair.hit(target, SWING);

      assertThat(hit.damage()).isCloseTo(SWING + absorbed * gut.getConfig().shareByLevel[0], within(0.01D));
      assertThat(cues.sent(CoiledGut.CUE)).isTrue();
    }
  }

  @Test
  void theWaistCoilIsNotKeptToItsOwner() {
    pair.learn(AbilitySlot.THIRD, 1, CoiledGut.class);
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      take(6D);

      assertThat(cues.named(CoiledGut.STORE_CUE)).hasSize(1).noneMatch(HerbalismCueSpy.Sent::ownOnly);
    }
  }

  @Test
  void theStoreIsSpentByOneHit() {
    pair.learn(AbilitySlot.THIRD, 1, CoiledGut.class);
    take(6D);
    pair.hit(target, SWING);

    assertThat(pair.hit(target, SWING).damage()).isEqualTo(SWING);
  }

  @Test
  void aHigherLevelReleasesALargerShareAndCap() {
    CoiledGut gut = pair.learn(AbilitySlot.THIRD, 1, CoiledGut.class);
    storeAtLeast(40D);
    double low = pair.hit(target, SWING).damage() - SWING;

    pair.learn(AbilitySlot.THIRD, 3, CoiledGut.class);
    pair.feed(20, 5F);
    storeAtLeast(40D);
    double high = pair.hit(target, SWING).damage() - SWING;

    assertThat(low).isCloseTo(gut.getConfig().capByLevel[0], within(0.01D));
    assertThat(high).isCloseTo(gut.getConfig().capByLevel[2], within(0.01D));
  }

  @Test
  void theStoreLapsesWhenNoHitFeedsItInTime() {
    CoiledGut gut = pair.learn(AbilitySlot.THIRD, 1, CoiledGut.class);
    gut.getConfig().windowMillis = 100L;
    take(6D);

    pause(200L);

    assertThat(pair.hit(target, SWING).damage()).isEqualTo(SWING);
  }

  @Test
  void onlyAMaceOrSpearReleasesTheStore() {
    CoiledGut gut = pair.learn(AbilitySlot.THIRD, 1, CoiledGut.class);
    double absorbed = take(6D);
    pair.sword();

    assertThat(pair.hit(target, SWING).damage()).isEqualTo(SWING);

    pair.spear();
    assertThat(pair.hit(target, SWING).damage())
        .isCloseTo(SWING + absorbed * gut.getConfig().shareByLevel[0], within(0.01D));
  }

  @Test
  void withoutTheMutationAbsorbedHitsStoreNothing() {
    take(6D);

    assertThat(pair.hit(target, SWING).damage()).isEqualTo(SWING);
  }

  /** The bench player takes a mob hit; the damage Iron Stomach absorbed from it. */
  private double take(double damage) {
    return damage - pair.struckBy(brute, damage).damage();
  }

  private void storeAtLeast(double total) {
    double stored = 0D;
    for (int i = 0; i < 20 && stored < total; i++) {
      pair.feed(20, 5F);
      stored += take(10D);
    }
    assertThat(stored).isGreaterThanOrEqualTo(total);
  }

  private static void pause(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
