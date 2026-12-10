package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The glyph stream and attune cues, which carry one stream per source of table power. */
class EnchantingCuesTest {
  @Test
  void aTintedStreamFromEveryShelfOfAFullTableFitsInOneCue() {
    List<Vec3> sources = new ArrayList<>();
    for (int index = 0; index < 15; index++) {
      sources.add(new Vec3(index - 7D, 1D, 2D));
    }

    FxArgs args = EnchantingCues.streamArgs(new Vec3(0D, 1D, 0D), sources, "phantom", new Rgb(120, 160, 255));

    assertThat(args.names().size()).isLessThanOrEqualTo(FxArgs.MAX_ENTRIES);
    int count = args.integer("count", 0);
    assertThat(count).isEqualTo(EnchantingCues.MAX_STREAMS);
    assertThat(args.number("x" + (count - 1), 0D)).isEqualTo(count - 1 - 7D);
    assertThat(args.integer("n" + (count - 1), 0)).isPositive();
  }
}
