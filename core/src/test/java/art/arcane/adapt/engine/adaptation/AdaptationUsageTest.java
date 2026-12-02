package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.util.common.format.C;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AdaptationUsageTest {
  @Test
  void aBukkitServerShowsTheUsageTrimmed() {
    assertThat(AdaptationUsage.shown("  Sneak + swap hands ", false, false)).isEqualTo("Sneak + swap hands");
  }

  @Test
  void aModdedServerHidesTheUsageOfAKeyedAdaptation() {
    assertThat(AdaptationUsage.shown("Sneak + swap hands", true, true)).isEmpty();
  }

  @Test
  void aModdedServerShowsTheUsageOfAnAdaptationWithNoKey() {
    assertThat(AdaptationUsage.shown(" Stay sneaking, still, and empty-handed ", true, false))
        .isEqualTo("Stay sneaking, still, and empty-handed");
  }

  @Test
  void aMissingUsageShowsNothing() {
    assertThat(AdaptationUsage.shown(null, false, false)).isEmpty();
    assertThat(AdaptationUsage.shown(null, true, false)).isEmpty();
    assertThat(AdaptationUsage.lore("")).isEmpty();
  }

  @Test
  void theLoreLineIsOneGreyBullet() {
    List<String> lore = AdaptationUsage.lore("Sneak + swap hands");

    assertThat(lore).containsExactly(C.DARK_GRAY + "• " + C.GRAY + "Sneak + swap hands");
  }
}
