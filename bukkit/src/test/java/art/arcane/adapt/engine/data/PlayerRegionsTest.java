package art.arcane.adapt.engine.data;

import art.arcane.volmlib.util.mantle.runtime.Mantle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PlayerRegionsTest {
  private static final UUID PLAYER = new UUID(0L, 1L);

  private final PlayerRegions players = new PlayerRegions();

  @ParameterizedTest
  @CsvSource({"-513, -2, -1", "-512, -2, -1", "-1, -1, 0", "0, -1, 0", "511, 0, 1", "512, 0, 1"})
  void aPositionOnEitherSideOfARegionBorderWantsBothRegions(int x, int lower, int upper) {
    assertThat(players.move(PLAYER, x, 256)).containsExactlyInAnyOrder(Mantle.key(lower, 0), Mantle.key(upper, 0));
    assertThat(players.occupied()).containsExactlyInAnyOrder(Mantle.key(lower, 0), Mantle.key(upper, 0));
  }

  @Test
  void aNearRegionIsWantedWhenItComesWithinReachAndAgainAtItsEdge() {
    assertThat(players.move(PLAYER, 256, 256)).containsExactly(Mantle.key(0, 0));
    assertThat(players.move(PLAYER, 511 - PlayerRegions.REACH_BLOCKS, 256)).isEmpty();
    assertThat(players.move(PLAYER, 512 - PlayerRegions.REACH_BLOCKS, 256)).containsExactly(Mantle.key(1, 0));
    assertThat(players.move(PLAYER, 480, 256)).isEmpty();
    assertThat(players.occupied()).containsExactly(Mantle.key(0, 0));
    assertThat(players.move(PLAYER, 512 - PlayerRegions.EDGE_BLOCKS, 256)).containsExactly(Mantle.key(1, 0));
    assertThat(players.occupied()).containsExactlyInAnyOrder(Mantle.key(0, 0), Mantle.key(1, 0));
  }

  @Test
  void aPlayerWhoStaysNearARegionNeverWantsItAgain() {
    players.move(PLAYER, 450, 256);

    for (int step = 0; step < 50; step++) {
      assertThat(players.move(PLAYER, 440 + step % 20, 256)).isEmpty();
    }
  }

  @Test
  void aPlayerWhoLeftTheWorldOccupiesNothing() {
    UUID other = new UUID(0L, 2L);
    players.move(PLAYER, 256, 256);
    players.move(other, 5_376, 256);

    players.retain(Set.of(other));

    assertThat(players.occupied()).containsExactly(Mantle.key(10, 0));
  }
}
