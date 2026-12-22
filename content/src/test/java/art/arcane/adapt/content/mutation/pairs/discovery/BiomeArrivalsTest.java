package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Fresh arrivals in a biome: the first landing after coming back from a long time away. */
class BiomeArrivalsTest {
  private static final long WINDOW = 600_000L;
  private static final UUID PLAYER = UUID.randomUUID();
  private static final Id PLAINS = Id.minecraft("plains");
  private static final Id DESERT = Id.minecraft("desert");

  private final Map<UUID, Map<Id, Long>> seen = new ConcurrentHashMap<>();
  private final Map<UUID, Id> arrival = new ConcurrentHashMap<>();
  private final BiomeArrivals arrivals = new BiomeArrivals(seen, arrival);

  @Test
  void aFallInTheHomeBiomeAfterTenMinutesThereHurtsAsUsual() {
    arrivals.seed(PLAYER, PLAINS, 0L);
    for (long now = 1_000L; now <= WINDOW + 60_000L; now += 30_000L) {
      arrivals.walk(PLAYER, PLAINS, now, WINDOW);
    }

    assertThat(arrivals.land(PLAYER, PLAINS, WINDOW + 61_000L, WINDOW)).isFalse();
  }

  @Test
  void theFirstFallAfterWalkingIntoAFreshBiomeCounts() {
    arrivals.seed(PLAYER, PLAINS, 0L);
    arrivals.walk(PLAYER, DESERT, 5_000L, WINDOW);
    arrivals.walk(PLAYER, DESERT, 6_000L, WINDOW);

    assertThat(arrivals.land(PLAYER, DESERT, 7_000L, WINDOW)).isTrue();
  }

  @Test
  void onlyTheFirstFallAfterArrivingCounts() {
    arrivals.seed(PLAYER, PLAINS, 0L);
    arrivals.walk(PLAYER, DESERT, 5_000L, WINDOW);
    arrivals.land(PLAYER, DESERT, 7_000L, WINDOW);

    assertThat(arrivals.land(PLAYER, DESERT, 9_000L, WINDOW)).isFalse();
  }

  @Test
  void aBiomeLeftForTheWholeWindowCountsAgain() {
    arrivals.seed(PLAYER, DESERT, 0L);
    arrivals.walk(PLAYER, PLAINS, 1_000L, WINDOW);
    arrivals.land(PLAYER, PLAINS, 2_000L, WINDOW);

    arrivals.walk(PLAYER, DESERT, 2_000L + WINDOW, WINDOW);

    assertThat(arrivals.land(PLAYER, DESERT, 3_000L + WINDOW, WINDOW)).isTrue();
  }

  @Test
  void aBiomeLeftBrieflyDoesNotCountAgain() {
    arrivals.seed(PLAYER, DESERT, 0L);
    arrivals.walk(PLAYER, PLAINS, 1_000L, WINDOW);
    arrivals.land(PLAYER, PLAINS, 2_000L, WINDOW);

    arrivals.walk(PLAYER, DESERT, 60_000L, WINDOW);

    assertThat(arrivals.land(PLAYER, DESERT, 61_000L, WINDOW)).isFalse();
  }

  @Test
  void aFallAcrossABorderIntoAFreshBiomeCounts() {
    arrivals.seed(PLAYER, PLAINS, 0L);

    assertThat(arrivals.land(PLAYER, DESERT, 1_000L, WINDOW)).isTrue();
  }

  @Test
  void walkingOnIntoAStaleBiomeDropsTheEarlierArrival() {
    arrivals.seed(PLAYER, PLAINS, 0L);
    arrivals.walk(PLAYER, DESERT, 1_000L, WINDOW);
    arrivals.walk(PLAYER, PLAINS, 2_000L, WINDOW);

    assertThat(arrivals.land(PLAYER, PLAINS, 3_000L, WINDOW)).isFalse();
  }

  @Test
  void hoppingBackAndForthAcrossABorderGivesNothingAfterTheFirstLanding() {
    arrivals.seed(PLAYER, PLAINS, 0L);
    arrivals.walk(PLAYER, DESERT, 1_000L, WINDOW);
    arrivals.land(PLAYER, DESERT, 1_500L, WINDOW);

    for (long now = 2_000L; now < 20_000L; now += 2_000L) {
      arrivals.walk(PLAYER, (now / 2_000L) % 2 == 0 ? PLAINS : DESERT, now, WINDOW);
      assertThat(arrivals.land(PLAYER, (now / 2_000L) % 2 == 0 ? PLAINS : DESERT, now + 500L, WINDOW)).isFalse();
    }
  }

  @Test
  void theJoinBiomeIsNoArrival() {
    arrivals.seed(PLAYER, PLAINS, 0L);

    assertThat(arrivals.land(PLAYER, PLAINS, 1_000L, WINDOW)).isFalse();
  }
}
