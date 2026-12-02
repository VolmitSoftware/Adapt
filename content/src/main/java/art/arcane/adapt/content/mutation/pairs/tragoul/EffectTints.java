package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;

/** The vanilla potion colour of the effects TragOul passes on, for cues that carry an effect's own colour. */
final class EffectTints {
  static final Rgb PLAGUE = new Rgb(78, 120, 40);

  private static final Map<Id, Rgb> TINTS = Map.ofEntries(
      Map.entry(Id.minecraft("poison"), new Rgb(135, 163, 99)),
      Map.entry(Id.minecraft("weakness"), new Rgb(72, 77, 72)),
      Map.entry(Id.minecraft("slowness"), new Rgb(139, 175, 224)),
      Map.entry(Id.minecraft("wither"), new Rgb(115, 97, 86)),
      Map.entry(Id.minecraft("hunger"), new Rgb(88, 118, 83)),
      Map.entry(Id.minecraft("nausea"), new Rgb(85, 29, 74)),
      Map.entry(Id.minecraft("blindness"), new Rgb(31, 31, 35)),
      Map.entry(Id.minecraft("mining_fatigue"), new Rgb(74, 66, 23)),
      Map.entry(Id.minecraft("levitation"), new Rgb(206, 255, 255)),
      Map.entry(Id.minecraft("darkness"), new Rgb(41, 39, 33)),
      Map.entry(Id.minecraft("glowing"), new Rgb(148, 160, 97)),
      Map.entry(Id.minecraft("bad_omen"), new Rgb(11, 97, 56)));

  private EffectTints() {
  }

  static Rgb of(Id effect) {
    return TINTS.getOrDefault(effect, PLAGUE);
  }
}
