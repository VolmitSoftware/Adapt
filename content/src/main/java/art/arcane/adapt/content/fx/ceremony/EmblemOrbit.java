package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;

/**
 * The things of a skill that circle its masterwork: they spiral in along the ground while the figure gathers, climb
 * with the pillar at the strike, ring the head under the crown and fly apart as it fades. Poses are pure functions of
 * the tick, centred on the player's feet.
 */
public final class EmblemOrbit {
  /** Emblems circling one masterwork. */
  public static final int PARTS = 8;
  /** The tick the emblems start to climb, the strike of the figure. */
  public static final int STRIKE = 20;
  /** The tick the emblems reach the crown. */
  public static final int CROWN = 36;
  /** The tick the emblems fly apart. */
  public static final int PART = 70;
  /** The tick every emblem has shrunk to nothing. */
  public static final int LENGTH = 84;
  /** Ticks between pose updates; each update eases over the whole step. */
  public static final int STEP = 2;
  static final double GONE = 0.001D;
  private static final List<Id> PLAIN = List.of(Id.minecraft("nether_star"));
  private static final Map<String, List<Id>> EMBLEMS = Map.ofEntries(
      emblems("agility", "feather", "leather_boots", "rabbit_foot"),
      emblems("architect", "bricks", "scaffolding", "brush"),
      emblems("axes", "iron_axe", "oak_log", "diamond_axe"),
      emblems("blocking", "shield", "iron_chestplate", "iron_ingot"),
      emblems("brewing", "brewing_stand", "blaze_powder", "nether_wart", "glass_bottle"),
      emblems("chronos", "clock", "repeater", "amethyst_shard"),
      emblems("crafting", "crafting_table", "anvil", "smithing_table"),
      emblems("discovery", "compass", "map", "spyglass"),
      emblems("enchanting", "enchanted_book", "lapis_lazuli", "experience_bottle"),
      emblems("excavation", "iron_shovel", "flint", "clay_ball"),
      emblems("golemancy", "carved_pumpkin", "iron_block", "copper_block", "snow_block"),
      emblems("herbalism", "wheat", "poppy", "bone_meal", "honeycomb"),
      emblems("hunter", "bone", "rabbit_hide", "leather"),
      emblems("kinetics", "mace", "slime_ball", "wind_charge"),
      emblems("nether", "blaze_rod", "magma_cream", "nether_star"),
      emblems("pickaxe", "iron_pickaxe", "diamond", "raw_gold", "emerald"),
      emblems("ranged", "bow", "arrow", "crossbow", "spectral_arrow"),
      emblems("rift", "ender_pearl", "ender_eye", "chorus_fruit"),
      emblems("seaborne", "trident", "nautilus_shell", "prismarine_crystals", "heart_of_the_sea"),
      emblems("stealth", "phantom_membrane", "ink_sac", "gold_nugget"),
      emblems("swords", "iron_sword", "diamond_sword", "golden_sword", "netherite_sword"),
      emblems("taming", "lead", "bone", "saddle", "name_tag"),
      emblems("tragoul", "skeleton_skull", "bone", "nether_wart", "redstone"),
      emblems("unarmed", "leather", "white_wool", "rabbit_foot"));

  private EmblemOrbit() {
  }

  /** The items that circle {@code skill}'s masterwork: its own for a built-in skill, else a nether star. */
  public static List<Id> emblems(Id skill) {
    List<Id> emblems = skill != null && Id.ADAPT.equals(skill.namespace()) ? EMBLEMS.get(skill.path()) : null;
    return emblems == null ? PLAIN : emblems;
  }

  /** The built-in skills' emblems by skill name. */
  public static Map<String, List<Id>> all() {
    return EMBLEMS;
  }

  /** The item emblem {@code part} of {@code skill}'s masterwork shows. */
  public static Id look(Id skill, int part) {
    List<Id> emblems = emblems(skill);
    return emblems.get(Math.floorMod(part, emblems.size()));
  }

  /** Where emblem {@code part} stands at {@code tick}, from 0 to {@link #LENGTH}. */
  public static Transform pose(int part, int tick) {
    double base = (Math.PI * 2D * part) / PARTS;
    double radius;
    double height;
    double size;
    double turned;
    if (tick <= STRIKE) {
      double in = ease(span(tick, 0, STRIKE));
      radius = 3.4D - (2.3D * in);
      height = 0.3D + (0.7D * in);
      size = GONE + (0.5D * in);
      turned = 1.5D * Math.PI * in;
    } else if (tick <= CROWN) {
      double up = ease(span(tick, STRIKE, CROWN));
      radius = 1.1D - (0.3D * up);
      height = 1D + (1.6D * up);
      size = 0.5D + (0.1D * up);
      turned = (1.5D * Math.PI) + (Math.PI * up);
    } else if (tick <= PART) {
      double round = span(tick, CROWN, PART);
      radius = 0.8D;
      height = 2.6D;
      size = 0.6D;
      turned = (2.5D * Math.PI) + (Math.PI * round);
    } else {
      double apart = ease(span(tick, PART, LENGTH));
      radius = 0.8D + (1.8D * apart);
      height = 2.6D + (0.5D * apart);
      size = Math.max(GONE, 0.6D * (1D - apart));
      turned = (3.5D * Math.PI) + (0.5D * Math.PI * apart);
    }
    double angle = base + turned;
    Vec3 at = new Vec3(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
    Quat facing = Quat.axisAngle(0F, 1F, 0F, (float) -(angle + (Math.PI / 2D)));
    return new Transform(at, facing, new Vec3(size, size, size), Quat.IDENTITY);
  }

  private static Map.Entry<String, List<Id>> emblems(String skill, String... items) {
    Id[] ids = new Id[items.length];
    for (int index = 0; index < items.length; index++) {
      ids[index] = Id.minecraft(items[index]);
    }
    return Map.entry(skill, List.of(ids));
  }

  private static double ease(double value) {
    double clamped = Math.max(0D, Math.min(1D, value));
    return clamped * clamped * (3D - (2D * clamped));
  }

  private static double span(int tick, int from, int to) {
    return to <= from ? 1D : Math.max(0D, Math.min(1D, (double) (tick - from) / (to - from)));
  }
}
