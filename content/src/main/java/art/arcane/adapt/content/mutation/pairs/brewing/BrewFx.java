package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/** What brewing effects send: the colour a brew draws in, the way a drinker's body faces, and tinted potion swirls. */
public final class BrewFx {
  private static final Id ENTITY_EFFECT = Id.minecraft("entity_effect");
  private static final Map<String, Integer> EFFECT_COLORS = Map.ofEntries(
      Map.entry("speed", 0x33EBFF), Map.entry("slowness", 0x8BAFE0), Map.entry("haste", 0xD9C043),
      Map.entry("mining_fatigue", 0x4A4217), Map.entry("strength", 0xFFC700), Map.entry("instant_health", 0xF82423),
      Map.entry("instant_damage", 0xA9656A), Map.entry("jump_boost", 0xFDFF84), Map.entry("nausea", 0x551D4A),
      Map.entry("regeneration", 0xCD5CAB), Map.entry("resistance", 0x9146F0), Map.entry("fire_resistance", 0xFF9900),
      Map.entry("water_breathing", 0x98DAC0), Map.entry("invisibility", 0xF6F6F6), Map.entry("blindness", 0x1F1F23),
      Map.entry("night_vision", 0xC2FF66), Map.entry("hunger", 0x587653), Map.entry("weakness", 0x484D48),
      Map.entry("poison", 0x87A363), Map.entry("wither", 0x736156), Map.entry("health_boost", 0xF87D23),
      Map.entry("absorption", 0x2552A5), Map.entry("saturation", 0xF82423), Map.entry("glowing", 0x94A061),
      Map.entry("levitation", 0xCEFFFF), Map.entry("luck", 0x59C106), Map.entry("unluck", 0xC0A44D),
      Map.entry("slow_falling", 0xF3CFB9), Map.entry("conduit_power", 0x1DC2D1), Map.entry("dolphins_grace", 0x88A3BE),
      Map.entry("darkness", 0x292721), Map.entry("wind_charged", 0xBDC9FF), Map.entry("weaving", 0x78695A),
      Map.entry("oozing", 0x99FFA3), Map.entry("infested", 0x8C9B8C));

  private BrewFx() {
  }

  /** The colour of {@code item}'s liquid: its own bottle colour, else the vanilla mix of its effects. */
  public static Rgb color(@Nullable ItemRef item) {
    PotionContents contents = item == null || item.isEmpty() ? null : item.potionContents().orElse(null);
    if (contents != null && contents.color() != null) {
      return contents.color();
    }
    return color(Brews.effects(item));
  }

  /** The vanilla mix of {@code effects}' colours, each weighed by its amplifier plus one; brewing glass when none has one. */
  public static Rgb color(List<EffectInstance> effects) {
    double red = 0D;
    double green = 0D;
    double blue = 0D;
    double weight = 0D;
    for (EffectInstance effect : effects) {
      Integer packed = Id.MINECRAFT.equals(effect.type().namespace()) ? EFFECT_COLORS.get(effect.type().path()) : null;
      if (packed == null) {
        continue;
      }
      double share = effect.amplifier() + 1D;
      red += ((packed >> 16) & 0xFF) * share;
      green += ((packed >> 8) & 0xFF) * share;
      blue += (packed & 0xFF) * share;
      weight += share;
    }
    if (weight <= 0D) {
      return SkillMaterial.BREWING_GLASS;
    }
    return new Rgb((int) Math.round(red / weight), (int) Math.round(green / weight), (int) Math.round(blue / weight));
  }

  /** The vanilla colour of {@code effect}; brewing glass for an effect without one. */
  public static Rgb color(Id effect) {
    Integer packed = Id.MINECRAFT.equals(effect.namespace()) ? EFFECT_COLORS.get(effect.path()) : null;
    return packed == null ? SkillMaterial.BREWING_GLASS : Rgb.of(packed);
  }

  /** The level way {@code player}'s body faces, sent as {@code direction} so a cue's offsets follow the body, not its motion. */
  public static Vec3 body(PlayerRef player) {
    return Vec3.fromRotation(player.location().yaw(), 0F);
  }

  /** A potion swirl particle in {@code color}. */
  public static ParticleSpec swirl(Rgb color) {
    return new ParticleSpec(ENTITY_EFFECT, new ParticleData.Color(color));
  }
}
