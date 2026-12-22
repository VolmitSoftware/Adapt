package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.ApiStatus;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The material each built-in skill's effects are drawn in, as colours: the skill colour ({@link #primary}), the second
 * material ({@link #secondary}) and the small highlight ({@link #accent}). The skill colour, the client palette colour
 * and every pair cue's lead and partner colours come from here; effects name a constant, never a hex literal.
 *
 * <p>A pair effect draws the action in the lead's material and the result in the partner's. Colours a skill carries at
 * run time (a potion's colour for Brewing, the struck ore for Pickaxe) come from the server, not from this table.
 */
@ApiStatus.Experimental
public enum SkillMaterial {
  AGILITY("agility", 0xE8EEF2, 0x8A6A4A),
  ARCHITECT("architect", 0x7FA8D8, 0xB8B0A2),
  AXES("axes", 0x6B4A2E, 0xA9B2B8, 0xD9922E),
  BLOCKING("blocking", 0x5A6470, 0x8FB8E0),
  BREWING("brewing", 0xDDEEFF, 0xEEF2F4),
  CHRONOS("chronos", 0xC9A24A, 0xE3CFA0, 0xA47BD6),
  CRAFTING("crafting", 0xE89A4A, 0xA8A29A, 0xFFD27A),
  DISCOVERY("discovery", 0xB8913A, 0x7FB8C8),
  ENCHANTING("enchanting", 0x7A3BB5, 0x3D2366, 0xB4F05A),
  EXCAVATION("excavation", 0xA87A3A, 0x4E4C4A),
  GOLEMANCY("golemancy", 0xC47A48, 0x40D8C8),
  HERBALISM("herbalism", 0x4DB344, 0x6B4A2E, 0xF2D35A),
  HUNTER("hunter", 0x7A5A3E, 0xD9CFB8, 0x6E1A14),
  KINETICS("kinetics", 0xF4F6F8, 0xE6854D),
  NETHER("nether", 0xFF8A2B, 0x3A3540, 0x4FC3D0),
  PICKAXE("pickaxe", 0x8F8F8F),
  RANGED("ranged", 0xF2EEE4, 0x9FD89A),
  RIFT("rift", 0xBB8ADD, 0x140C1C, 0xF4EEFF),
  SEABORNE("seaborne", 0x5FD6E8, 0x5FA89A, 0xF0FAFF),
  STEALTH("stealth", 0x2A2830, 0xA299BB, 0xC8D4DC),
  SWORDS("swords", 0xA9B2B8, 0xE8D9A0),
  TAMING("taming", 0xA07850, 0xE8C15A),
  TRAGOUL("tragoul", 0x8A1E1E, 0xE3DACA),
  UNARMED("unarmed", 0xE8E0D0, 0xF4E6D0);

  public static final Rgb AGILITY_AIR = AGILITY.primary();
  public static final Rgb AGILITY_LEATHER = AGILITY.secondary();
  public static final Rgb ARCHITECT_CHALK = ARCHITECT.primary();
  public static final Rgb ARCHITECT_MORTAR = ARCHITECT.secondary();
  public static final Rgb AXES_BARK = AXES.primary();
  public static final Rgb AXES_STEEL = AXES.secondary();
  public static final Rgb AXES_AMBER = AXES.accent();
  public static final Rgb BLOCKING_SLATE = BLOCKING.primary();
  public static final Rgb BLOCKING_GLASS = BLOCKING.secondary();
  public static final Rgb BREWING_GLASS = BREWING.primary();
  public static final Rgb BREWING_VAPOUR = BREWING.secondary();
  public static final Rgb CHRONOS_BRASS = CHRONOS.primary();
  public static final Rgb CHRONOS_SAND = CHRONOS.secondary();
  public static final Rgb CHRONOS_AMETHYST = CHRONOS.accent();
  public static final Rgb CRAFTING_WARM_IRON = CRAFTING.primary();
  public static final Rgb CRAFTING_COLD_IRON = CRAFTING.secondary();
  public static final Rgb CRAFTING_SPARK = CRAFTING.accent();
  public static final Rgb DISCOVERY_BRASS = DISCOVERY.primary();
  public static final Rgb DISCOVERY_GLINT = DISCOVERY.secondary();
  public static final Rgb ENCHANTING_INK = ENCHANTING.primary();
  public static final Rgb ENCHANTING_DARK_INK = ENCHANTING.secondary();
  public static final Rgb ENCHANTING_EXPERIENCE = ENCHANTING.accent();
  public static final Rgb EXCAVATION_SOIL = EXCAVATION.primary();
  public static final Rgb EXCAVATION_FLINT = EXCAVATION.secondary();
  public static final Rgb GOLEMANCY_COPPER = GOLEMANCY.primary();
  public static final Rgb GOLEMANCY_RUNE = GOLEMANCY.secondary();
  /** The plates of an iron golem body, where a copper golem shows {@link #GOLEMANCY_COPPER}. */
  public static final Rgb GOLEMANCY_IRON = Rgb.of(0xB8BCC0);
  public static final Rgb HERBALISM_LEAF = HERBALISM.primary();
  /** Only for the soil side of a plant: roots and compost. */
  public static final Rgb HERBALISM_ROOT = HERBALISM.secondary();
  public static final Rgb HERBALISM_POLLEN = HERBALISM.accent();
  public static final Rgb HUNTER_HIDE = HUNTER.primary();
  public static final Rgb HUNTER_BONE = HUNTER.secondary();
  public static final Rgb HUNTER_BLOOD = HUNTER.accent();
  public static final Rgb KINETICS_AIR = KINETICS.primary();
  public static final Rgb KINETICS_IMPACT = KINETICS.secondary();
  public static final Rgb NETHER_EMBER = NETHER.primary();
  /** An ember once it has cooled. */
  public static final Rgb NETHER_CRUST = NETHER.secondary();
  /** Embers on soul sand and soul soil. */
  public static final Rgb NETHER_SOUL = NETHER.accent();
  public static final Rgb PICKAXE_STONE = PICKAXE.primary();
  public static final Rgb RANGED_FLETCHING = RANGED.primary();
  public static final Rgb RANGED_LIGHT = RANGED.secondary();
  public static final Rgb RIFT_VIOLET = RIFT.primary();
  public static final Rgb RIFT_VOID = RIFT.secondary();
  public static final Rgb RIFT_PINPRICK = RIFT.accent();
  public static final Rgb SEABORNE_WATER = SEABORNE.primary();
  public static final Rgb SEABORNE_PRISMARINE = SEABORNE.secondary();
  public static final Rgb SEABORNE_FOAM = SEABORNE.accent();
  public static final Rgb STEALTH_SMOKE = STEALTH.primary();
  public static final Rgb STEALTH_WOOL = STEALTH.secondary();
  public static final Rgb STEALTH_GLASS = STEALTH.accent();
  public static final Rgb SWORDS_STEEL = SWORDS.primary();
  public static final Rgb SWORDS_GOLD = SWORDS.secondary();
  public static final Rgb TAMING_HIDE = TAMING.primary();
  public static final Rgb TAMING_GOLD = TAMING.secondary();
  public static final Rgb TRAGOUL_BLOOD = TRAGOUL.primary();
  public static final Rgb TRAGOUL_IVORY = TRAGOUL.secondary();
  public static final Rgb UNARMED_LINEN = UNARMED.primary();
  public static final Rgb UNARMED_WARM_WHITE = UNARMED.secondary();

  private final Id skill;
  private final List<Rgb> colors;

  SkillMaterial(String skill, int... colors) {
    this.skill = Id.adapt(skill);
    this.colors = Arrays.stream(colors).mapToObj(Rgb::of).toList();
  }

  /** The material of {@code skill}, or empty for a skill this table does not know, such as an addon's. */
  public static Optional<SkillMaterial> find(Id skill) {
    for (SkillMaterial material : values()) {
      if (material.skill.equals(skill)) {
        return Optional.of(material);
      }
    }
    return Optional.empty();
  }

  /** The skill this material belongs to. */
  public Id skill() {
    return skill;
  }

  /** The skill colour: the main material, also the skill's chat and palette colour. */
  public Rgb primary() {
    return colors.get(0);
  }

  /** The second material, or the primary for a skill with one colour. */
  public Rgb secondary() {
    return colors.get(Math.min(1, colors.size() - 1));
  }

  /** The highlight used sparingly: the last colour, which is the secondary for a skill with two. */
  public Rgb accent() {
    return colors.get(colors.size() - 1);
  }

  /** Every colour of the material, primary first. */
  public List<Rgb> colors() {
    return colors;
  }
}
