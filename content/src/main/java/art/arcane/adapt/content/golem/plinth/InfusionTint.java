package art.arcane.adapt.content.golem.plinth;

import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;

/** The colours an infusion's vortex wears: one per aspect, or the Masterwork Heart's prismatic set, one per arm. */
record InfusionTint(List<Rgb> colors) {
  private static final InfusionTint SWIFTNESS = tint(0xA8F0FF);
  private static final InfusionTint MIGHT = tint(0xA4A7AE);
  private static final InfusionTint EMBER = tint(0xFF7A1A);
  private static final InfusionTint TIDE = tint(0x1E50E6);
  private static final InfusionTint ORDER = tint(0xFFC830);
  private static final InfusionTint ENTROPY = tint(0xA040F0);
  private static final InfusionTint BULWARK = tint(0x4A1E78);
  private static final InfusionTint MASTERWORK_HEART = tint(0xFFF0B4, 0x8CF0FF, 0xFFA0F0, 0xA8FFC0);

  InfusionTint {
    colors = List.copyOf(colors);
    if (colors.isEmpty()) {
      throw new IllegalArgumentException("An infusion tint needs at least one colour");
    }
  }

  static InfusionTint of(Infusion infusion) {
    return infusion.runeAspect().map(InfusionTint::of).orElse(MASTERWORK_HEART);
  }

  static InfusionTint of(GolemRuneType aspect) {
    return switch (aspect) {
      case SWIFTNESS -> SWIFTNESS;
      case MIGHT -> MIGHT;
      case EMBER -> EMBER;
      case TIDE -> TIDE;
      case ORDER -> ORDER;
      case ENTROPY -> ENTROPY;
      case BULWARK -> BULWARK;
    };
  }

  /** The colour of arm {@code index}, cycling through the set. */
  Rgb color(int index) {
    return colors.get(Math.floorMod(index, colors.size()));
  }

  Rgb color() {
    return colors.getFirst();
  }

  private static InfusionTint tint(int... packed) {
    List<Rgb> colors = new ArrayList<>(packed.length);
    for (int rgb : packed) {
      colors.add(Rgb.of(rgb));
    }
    return new InfusionTint(colors);
  }
}
