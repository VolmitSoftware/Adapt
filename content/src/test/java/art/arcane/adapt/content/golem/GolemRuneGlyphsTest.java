package art.arcane.adapt.content.golem;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GolemRuneGlyphsTest {
  @Test
  void packsEachRuneIntoFiveBitsFirstRuneLowest() {
    int packed = GolemRuneGlyphs.pack(List.of(new GolemRune(GolemRuneType.SWIFTNESS, 1), new GolemRune(GolemRuneType.BULWARK, 3)));

    assertThat(packed & 0b11111).isEqualTo(1);
    assertThat((packed >> 5) & 0b111).isEqualTo(GolemRuneType.BULWARK.ordinal() + 1);
    assertThat((packed >> 8) & 0b11).isEqualTo(2);
  }

  @Test
  void packsNothingForNoRunes() {
    assertThat(GolemRuneGlyphs.pack(List.of())).isZero();
  }

  @Test
  void tintsEveryAspect() {
    for (GolemRuneType aspect : GolemRuneType.values()) {
      assertThat(GolemRuneGlyphs.tint(aspect)).isNotNull();
    }
  }
}
