package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** Slotted runes drawn on the golem's body as glyphs where clients draw layers. */
public final class GolemRuneGlyphs {
  private static final int BITS_PER_RUNE = 5;
  private static final int MAX_GLYPHS = 6;

  private GolemRuneGlyphs() {
  }

  public static void show(MobRef body, List<GolemRune> runes) {
    LayerPort layers = LayerPort.current();
    if (body == null || !layers.available()) {
      return;
    }
    if (runes.isEmpty()) {
      layers.hide(body, GolemancyDeclarations.LAYER_RUNES);
      return;
    }
    layers.show(body, LayerSpec.of(GolemancyDeclarations.LAYER_RUNES).value(pack(runes)).tint(tint(runes.getFirst().aspect())));
  }

  /** A twin-core golem shows its two core gems high on its chest; a single core shows none. */
  public static void showCores(MobRef body, int cores) {
    LayerPort layers = LayerPort.current();
    if (body == null || !layers.available()) {
      return;
    }
    if (cores < 2) {
      layers.hide(body, GolemancyDeclarations.LAYER_TWIN_CORES);
      return;
    }
    layers.show(body, LayerSpec.of(GolemancyDeclarations.LAYER_TWIN_CORES));
  }

  /** Takes the masterwork filigree off a golem that is no longer one. */
  public static void hideFiligree(MobRef body) {
    LayerPort layers = LayerPort.current();
    if (body != null && layers.available()) {
      layers.hide(body, GolemancyDeclarations.LAYER_FILIGREE);
    }
  }

  /** Each rune as five bits, first rune lowest: aspect ordinal plus one in the low three, tier minus one in the high two. */
  public static int pack(List<GolemRune> runes) {
    int packed = 0;
    for (int index = 0; index < runes.size() && index < MAX_GLYPHS; index++) {
      GolemRune rune = runes.get(index);
      int glyph = (rune.aspect().ordinal() + 1) | (Math.max(0, Math.min(3, rune.tier() - 1)) << 3);
      packed |= glyph << (index * BITS_PER_RUNE);
    }
    return packed;
  }

  public static Rgb tint(GolemRuneType aspect) {
    return switch (aspect) {
      case SWIFTNESS -> new Rgb(110, 230, 240);
      case MIGHT -> new Rgb(220, 60, 50);
      case EMBER -> new Rgb(255, 140, 40);
      case TIDE -> new Rgb(50, 110, 230);
      case ORDER -> new Rgb(240, 205, 80);
      case ENTROPY -> new Rgb(150, 70, 210);
      case BULWARK -> new Rgb(150, 160, 170);
    };
  }
}
