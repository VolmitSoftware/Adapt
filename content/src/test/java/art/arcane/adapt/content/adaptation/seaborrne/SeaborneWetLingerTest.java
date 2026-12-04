package art.arcane.adapt.content.adaptation.seaborrne;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SeaborneWetLingerTest {
  private final UUID player = UUID.randomUUID();

  @AfterEach
  void forget() {
    SeaborneWet.forget(player);
  }

  @Test
  void playerWithoutLingerNeverLingers() {
    assertThat(SeaborneWet.lingers(player, 0L)).isFalse();
    assertThat(SeaborneWet.lingers(player, Long.MAX_VALUE - 1L)).isFalse();
  }

  @Test
  void lingerHoldsUntilItsExpiry() {
    SeaborneWet.linger(player, 10_000L);
    assertThat(SeaborneWet.lingers(player, 9_999L)).isTrue();
    assertThat(SeaborneWet.lingers(player, 10_000L)).isFalse();
  }

  @Test
  void forgetEndsLingerAtOnce() {
    SeaborneWet.linger(player, 10_000L);
    SeaborneWet.forget(player);
    assertThat(SeaborneWet.lingers(player, 0L)).isFalse();
  }
}
