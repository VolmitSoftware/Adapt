package art.arcane.adapt.bukkit.event;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class SpearJabsTest {
  @Test
  void eachPrioritySeesTheFirstTickOfOnePlayersStab() {
    SpearJabs jabs = new SpearJabs();
    Player rider = mock(Player.class);
    Player miner = mock(Player.class);
    record Swing(int duration) {
    }
    Swing jab = new Swing(6);
    assertThat(jabs.firstDispatch(rider, jab, 10)).isTrue();
    assertThat(jabs.firstDispatch(rider, jab, 10)).isTrue();
    assertThat(jabs.firstDispatch(rider, jab, 11)).isFalse();
    assertThat(jabs.firstDispatch(miner, jab, 12)).isTrue();
    assertThat(jabs.firstDispatch(rider, new Swing(6), 13)).isTrue();
  }

  @Test
  void legacySwingsAreIdentifiedByTheTickTheyStarted() {
    SpearJabs jabs = new SpearJabs();
    Player player = mock(Player.class);
    assertThat(jabs.firstDispatch(player, 12001, 1)).isTrue();
    assertThat(jabs.firstDispatch(player, 12001, 2)).isFalse();
    assertThat(jabs.firstDispatch(player, 12020, 3)).isTrue();
  }
}
