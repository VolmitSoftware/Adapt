package art.arcane.adapt.content.adaptation.architect;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** A masterworked foundation's cooldown counts only the glass the catch used. */
class ArchitectFoundationCooldownTest {
  @Test
  void spentCooldownScalesWithGlassUsed() {
    assertThat(ArchitectFoundation.spentCooldown(5000L, 20, 20)).isZero();
    assertThat(ArchitectFoundation.spentCooldown(5000L, 20, 15)).isEqualTo(1250L);
    assertThat(ArchitectFoundation.spentCooldown(5000L, 20, 0)).isEqualTo(5000L);
  }

  @Test
  void spentCooldownNeverLeavesTheFullRange() {
    assertThat(ArchitectFoundation.spentCooldown(5000L, 20, 30)).isZero();
    assertThat(ArchitectFoundation.spentCooldown(5000L, 20, -4)).isEqualTo(5000L);
    assertThat(ArchitectFoundation.spentCooldown(5000L, 0, 0)).isEqualTo(5000L);
  }
}
