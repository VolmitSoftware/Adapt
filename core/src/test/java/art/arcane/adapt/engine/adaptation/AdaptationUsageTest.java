package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.util.common.format.C;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AdaptationUsageTest {
  @Test
  void aBukkitServerShowsTheUsageTrimmed() {
    assertThat(AdaptationUsage.shown("  Sneak + swap hands ", false)).isEqualTo("Sneak + swap hands");
  }

  @Test
  void aModdedServerShowsNoUsage() {
    assertThat(AdaptationUsage.shown("Sneak + swap hands", true)).isEmpty();
  }

  @Test
  void aMissingUsageShowsNothing() {
    assertThat(AdaptationUsage.shown(null, false)).isEmpty();
    assertThat(AdaptationUsage.lore("")).isEmpty();
  }

  @Test
  void theLoreLineIsOneGreyBullet() {
    List<String> lore = AdaptationUsage.lore("Sneak + swap hands");

    assertThat(lore).containsExactly(C.DARK_GRAY + "• " + C.GRAY + "Sneak + swap hands");
  }
}
