package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;

/** The colour each potion effect draws in. */
final class Potions {
  private static final Rgb WITCH = Rgb.of(0x8E3CB4);
  private static final Map<String, Rgb> COLORS = Map.ofEntries(
      Map.entry("speed", Rgb.of(0x33EBFF)), Map.entry("slowness", Rgb.of(0x8BAFE0)),
      Map.entry("haste", Rgb.of(0xD9C043)), Map.entry("mining_fatigue", Rgb.of(0x4A4217)),
      Map.entry("strength", Rgb.of(0xFFC700)), Map.entry("instant_health", Rgb.of(0xF82423)),
      Map.entry("instant_damage", Rgb.of(0xA9656A)), Map.entry("jump_boost", Rgb.of(0xFDFF84)),
      Map.entry("regeneration", Rgb.of(0xCD5CAB)), Map.entry("resistance", Rgb.of(0x9146F0)),
      Map.entry("fire_resistance", Rgb.of(0xFF9900)), Map.entry("water_breathing", Rgb.of(0x98DAC0)),
      Map.entry("invisibility", Rgb.of(0xF6F6F6)), Map.entry("night_vision", Rgb.of(0xC2FF66)),
      Map.entry("weakness", Rgb.of(0x484D48)), Map.entry("poison", Rgb.of(0x87A363)),
      Map.entry("wither", Rgb.of(0x736156)), Map.entry("absorption", Rgb.of(0x2552A5)),
      Map.entry("saturation", Rgb.of(0xF82423)), Map.entry("levitation", Rgb.of(0xCEFFFF)),
      Map.entry("luck", Rgb.of(0x59C106)), Map.entry("slow_falling", Rgb.of(0xF3CFB9)),
      Map.entry("hunger", Rgb.of(0x587653)), Map.entry("nausea", Rgb.of(0x551D4A)),
      Map.entry("blindness", Rgb.of(0x1F1F23)), Map.entry("darkness", Rgb.of(0x292721)));

  private Potions() {
  }

  /** The colour a vanilla effect's particles draw in; witch purple for any other. */
  static Rgb color(Id effect) {
    return COLORS.getOrDefault(effect.path(), WITCH);
  }
}
