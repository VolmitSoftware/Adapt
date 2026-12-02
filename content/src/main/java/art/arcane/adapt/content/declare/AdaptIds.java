package art.arcane.adapt.content.declare;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Every id Adapt registers beyond the ones its item definitions already carry, in one place. Particles are in
 * {@code AdaptParticles}; entity kinds are {@code EntityKind}.
 *
 * <p>Names the rework sheet uses for things that already have an id: {@code adapt:time_bottle} is
 * {@code adapt:chrono_time_bottle}, {@code adapt:web_bomb} is {@code adapt:bound_snowball}, a tool such as
 * {@code adapt:smoke_pellet} is {@code adapt:<skill>/tool/<name>}, a golem item is the id {@code GolemItems} gives it,
 * {@code adapt:baited_snare} is a state of {@link Blocks#SNARE}, and {@code adapt:dormant_golem} is the four
 * {@code dormant_golem_<body>} blocks.
 */
public final class AdaptIds {
  /** The source tag of Adapt's gravity turns. */
  public static final String GRAVITY_SOURCE = "adapt:gravity_shift";

  /** Styles of the eight entity kinds. A style named like its kind is the kind's plain form. */
  public static final class EntityStyles {
    // thrown item
    public static final Id THROWN_ITEM = Id.adapt("thrown_item");
    public static final Id THROWN_AXE = Id.adapt("thrown_axe");
    public static final Id THROWN_SKULL = Id.adapt("thrown_skull");
    public static final Id THROWN_PELLET = Id.adapt("thrown_pellet");
    public static final Id THROWN_WEB = Id.adapt("thrown_web");
    public static final Id THROWN_TIME_BOMB = Id.adapt("thrown_time_bomb");
    public static final Id THROWN_GLOBE = Id.adapt("thrown_globe");
    // thrown block
    public static final Id THROWN_BLOCK = Id.adapt("thrown_block");
    public static final Id FELLED_TREE = Id.adapt("felled_tree");
    // bolt
    public static final Id BOLT = Id.adapt("bolt");
    public static final Id CORPSE_LANCE = Id.adapt("corpse_lance");
    public static final Id SNARE_BOLT = Id.adapt("snare_bolt");
    public static final Id RICOCHET_BOLT = Id.adapt("ricochet_bolt");
    // hold anchor
    public static final Id HOLD_ANCHOR = Id.adapt("hold_anchor");
    public static final Id WEB_CAGE = Id.adapt("web_cage");
    // hook
    public static final Id HOOK = Id.adapt("hook");
    // decoy
    public static final Id DECOY = Id.adapt("decoy");
    public static final Id SHADOW_DECOY = Id.adapt("shadow_decoy");
    public static final Id SHADOW_DOUBLE = Id.adapt("shadow_double");
    // field
    public static final Id FIELD = Id.adapt("field");
    public static final Id SMOKE = Id.adapt("smoke");
    public static final Id STEAM_POOL = Id.adapt("steam_pool");
    public static final Id STASIS = Id.adapt("stasis");
    public static final Id TIME_FIELD = Id.adapt("time_field");
    public static final Id RIFT_GATE = Id.adapt("rift_gate");
    public static final Id TIDE_DOME = Id.adapt("tide_dome");
    // effect anchor
    public static final Id EFFECT_ANCHOR = Id.adapt("effect_anchor");

    private EntityStyles() {
    }
  }

  /** Registered blocks. The temporary family has no item, no drops, and removes itself. */
  public static final class Blocks {
    // temporary
    public static final Id FOUNDATION = Id.adapt("foundation");
    public static final Id WARD_WALL = Id.adapt("ward_wall");
    public static final Id SMOKE_WALL = Id.adapt("smoke_wall");
    public static final Id BONE_WALL = Id.adapt("bone_wall");
    public static final Id MUSHROOM_WALL = Id.adapt("mushroom_wall");
    public static final Id RAMPART_EARTH = Id.adapt("rampart_earth");
    public static final Id COOLED_BASALT = Id.adapt("cooled_basalt");
    public static final Id STEAM_CRUST = Id.adapt("steam_crust");
    public static final Id SHALLOW_GRAVE = Id.adapt("shallow_grave");
    public static final Id DRY_AIR = Id.adapt("dry_air");
    public static final Id SNARE_WEB = Id.adapt("snare_web");
    // placed
    public static final Id ELEVATOR = Id.adapt("elevator");
    public static final Id PLINTH = Id.adapt("plinth");
    public static final Id PEDESTAL = Id.adapt("pedestal");
    public static final Id WORK_NODE = Id.adapt("work_node");
    public static final Id DORMANT_GOLEM_SNOW = Id.adapt("dormant_golem_snow");
    public static final Id DORMANT_GOLEM_IRON = Id.adapt("dormant_golem_iron");
    public static final Id DORMANT_GOLEM_BONE = Id.adapt("dormant_golem_bone");
    public static final Id DORMANT_GOLEM_COPPER = Id.adapt("dormant_golem_copper");
    public static final Id TIDE_SHRINE = Id.adapt("tide_shrine");
    public static final Id RIFT_ANCHOR = Id.adapt("rift_anchor");
    public static final Id SCARECROW = Id.adapt("scarecrow");
    public static final Id SNARE = Id.adapt("snare");
    public static final Id CHARGE = Id.adapt("charge");
    public static final Id STAKE = Id.adapt("stake");
    public static final Id PREFAB_CRATE = Id.adapt("prefab_crate");
    public static final Id WARDED_SPAWNER = Id.adapt("warded_spawner");

    private Blocks() {
    }
  }

  /** Items that have no CustomItem definition today. An item that has one keeps that definition's id. */
  public static final class Items {
    public static final Id BLOOD_GLOBE = Id.adapt("blood_globe");
    public static final Id BONE_GLOBE = Id.adapt("bone_globe");
    public static final Id BLOOD_VIAL = Id.adapt("blood_vial");
    public static final Id CHISEL = Id.adapt("chisel");
    public static final Id COLLAR = Id.adapt("collar");
    public static final Id FIELD_SHIELD = Id.adapt("field_shield");
    public static final Id NETHERITE_SHIELD = Id.adapt("netherite_shield");
    public static final Id HAND_WRAPS = Id.adapt("hand_wraps");
    public static final Id MIXED_SPLASH = Id.adapt("mixed_splash");
    public static final Id MULTI_ARMOR = Id.adapt("multi_armor");
    public static final Id OMNI_TOOL = Id.adapt("omni_tool");
    public static final Id RUNED_BOOK = Id.adapt("runed_book");
    public static final Id SAP_BOTTLE = Id.adapt("sap_bottle");
    public static final Id SEA_CHART = Id.adapt("sea_chart");

    private Items() {
    }
  }

  /** Registered mob effects. A potion that grants one bespoke effect names the effect after the potion. */
  public static final class Effects {
    public static final Id VEIL = Id.adapt("veil");
    public static final Id BLEED = Id.adapt("bleed");
    public static final Id FRAILTY = Id.adapt("frailty");
    public static final Id HEAVY_FRAILTY = Id.adapt("heavy_frailty");
    public static final Id STASIS = Id.adapt("stasis");
    public static final Id LAVA_SIGHT = Id.adapt("lava_sight");
    public static final Id TIDE_SIGHT = Id.adapt("tide_sight");
    public static final Id DARK_SIGHT = Id.adapt("dark_sight");
    public static final Id BARK_HIDE = Id.adapt("bark_hide");
    public static final Id BITTEN_LUCK = Id.adapt("bitten_luck");
    public static final Id BRAWLER = Id.adapt("brawler");
    public static final Id COATED_RIM = Id.adapt("coated_rim");
    public static final Id FLEETFOOT = Id.adapt("fleetfoot");
    public static final Id HAMSTRUNG = Id.adapt("hamstrung");
    public static final Id HOBBLED = Id.adapt("hobbled");
    public static final Id PINNED = Id.adapt("pinned");
    /** Rift Resistance's own icon and name; the damage cut stays the hidden vanilla Resistance granted with it. */
    public static final Id RIFT_RESISTANCE = Id.adapt("rift_resistance");
    public static final Id SILENCED = Id.adapt("silenced");
    public static final Id SINKING = Id.adapt("sinking");
    public static final Id SLOWED_TIME = Id.adapt("slowed_time");
    public static final Id SPIRIT = Id.adapt("spirit");
    public static final Id STEADY_FOOTING = Id.adapt("steady_footing");
    public static final Id STONE_SKIN = Id.adapt("stone_skin");
    public static final Id SUSPENDED = Id.adapt("suspended");
    public static final Id WEIGHTED = Id.adapt("weighted");

    private Effects() {
    }
  }

  /** Registered potions. */
  public static final class Potions {
    // the eleven brews and the elixir
    public static final Id ABSORPTION = Id.adapt("absorption");
    public static final Id BLINDNESS = Id.adapt("blindness");
    public static final Id DARKNESS = Id.adapt("darkness");
    public static final Id DECAY = Id.adapt("decay");
    public static final Id FATIGUE = Id.adapt("fatigue");
    public static final Id HASTE = Id.adapt("haste");
    public static final Id HEALTH_BOOST = Id.adapt("health_boost");
    public static final Id HUNGER = Id.adapt("hunger");
    public static final Id NAUSEA = Id.adapt("nausea");
    public static final Id RESISTANCE = Id.adapt("resistance");
    public static final Id SATURATION = Id.adapt("saturation");
    public static final Id ELIXIR = Id.adapt("elixir");
    // pair abilities
    public static final Id BRAWLERS_DRAUGHT = Id.adapt("brawlers_draught");
    public static final Id BRINE_DRAUGHT = Id.adapt("brine_draught");
    public static final Id TIDE_DRAUGHT = Id.adapt("tide_draught");
    public static final Id EAGLE_DRAUGHT = Id.adapt("eagle_draught");
    public static final Id RIFT_DRAUGHT = Id.adapt("rift_draught");
    public static final Id WHETSTONE_OIL = Id.adapt("whetstone_oil");
    public static final Id CRIMSON_BASE = Id.adapt("crimson_base");
    public static final Id WARPED_BASE = Id.adapt("warped_base");
    public static final Id POPPY_TINCTURE = Id.adapt("poppy_tincture");

    private Potions() {
    }
  }

  /** Typed item data. */
  public static final class Components {
    public static final Id AGED = Id.adapt("aged");
    public static final Id APPRAISAL = Id.adapt("appraisal");
    public static final Id BREW_STRENGTH = Id.adapt("brew_strength");
    public static final Id HANDMADE = Id.adapt("handmade");
    public static final Id HEIRLOOM = Id.adapt("heirloom");
    public static final Id HOMEGROWN = Id.adapt("homegrown");
    public static final Id MASTERWORK = Id.adapt("masterwork");
    public static final Id SOUL_LINK = Id.adapt("soul_link");
    public static final Id VIAL_ENCHANT = Id.adapt("vial_enchant");

    private Components() {
    }
  }

  /** Static render layers the sheet names. Others are {@code <skill>/<name>}. */
  public static final class Layers {
    public static final Id UNARMED_PRESSURE_POINTS = LayerLook.declare(Id.adapt("unarmed/pressure_points"), LayerLook.pips(0x3F5FE0));
    public static final Id STEALTH_GHOST_PLATES = LayerLook.declare(Id.adapt("stealth/ghost_plates"), LayerLook.pips(0xC8D8FF));
    public static final Id STEALTH_DEATH_MARK = LayerLook.declare(Id.adapt("stealth/death_mark"), LayerLook.crack(LayerLook.Anchor.HEAD));

    private Layers() {
    }
  }

  /** Cues the sheet names with an id. Others are {@code <skill>/<name>}; shared ones have no skill. */
  public static final class Cues {
    // shared
    public static final Id SHOCK = Id.adapt("shock");
    public static final Id FLYIN = Id.adapt("flyin");
    public static final Id BREAK_WAVE = Id.adapt("break_wave");
    // skills
    public static final Id UNARMED_IRON_GUARD = Id.adapt("unarmed/iron_guard");
    public static final Id STEALTH_SHADOW_RIPOSTE = Id.adapt("stealth/shadow_riposte");
    public static final Id STEALTH_VOID_STEP = Id.adapt("stealth/void_step");
    // field looks, named by a field's look argument or by its style in adapt_fx/fields.json
    public static final Id FIELD_EDGE = Id.adapt("field/edge");
    public static final Id BLOCKING_WARD_SHELTER = Id.adapt("blocking/ward_shelter");
    public static final Id CHRONOS_TIME_FIELD = Id.adapt("chronos/time_field");
    public static final Id CHRONOS_STEEPED_FIELD = Id.adapt("chronos/steeped_field");
    public static final Id CHRONOS_STOPPED_AIR = Id.adapt("chronos/stopped_air");
    public static final Id SEABORNE_AIR_DOME = Id.adapt("seaborne/air_dome");
    public static final Id PICKAXE_DRY_MEMBRANE = Id.adapt("pickaxe/dry_membrane");
    public static final Id NETHER_STEAM_POOL = Id.adapt("nether/steam_pool");
    public static final Id STEALTH_STILL_DOME = Id.adapt("stealth/still_dome");
    public static final Id STEALTH_SMOKE_FIELD = Id.adapt("stealth/smoke_field");
    public static final Id GOLEMANCY_KENNEL_SHELL = Id.adapt("golemancy/kennel_shell");
    public static final Id BREWING_BREW_CLOUD = Id.adapt("brewing/brew_cloud");
    public static final Id BREWING_UPDRAFT_PAD = Id.adapt("brewing/updraft_pad");
    public static final Id AXES_LEAF_CURTAIN = Id.adapt("axes/leaf_curtain");
    public static final Id EXCAVATION_FOXHOLE_DOME = Id.adapt("excavation/foxhole_dome");
    public static final Id RANGED_DOSE_POOL = Id.adapt("ranged/dose_pool");
    /** Every field look above. */
    public static final List<Id> FIELD_LOOKS = List.of(FIELD_EDGE, BLOCKING_WARD_SHELTER, CHRONOS_TIME_FIELD,
        CHRONOS_STEEPED_FIELD, CHRONOS_STOPPED_AIR, SEABORNE_AIR_DOME, PICKAXE_DRY_MEMBRANE, NETHER_STEAM_POOL,
        STEALTH_STILL_DOME, STEALTH_SMOKE_FIELD, GOLEMANCY_KENNEL_SHELL, BREWING_BREW_CLOUD, BREWING_UPDRAFT_PAD,
        AXES_LEAF_CURTAIN, EXCAVATION_FOXHOLE_DOME, RANGED_DOSE_POOL);

    private Cues() {
    }
  }

  /** Movement kernels the sheet names. Others are {@code <skill>/<name>}. */
  public static final class Kernels {
    public static final Id STEALTH_SNEAK_STEP = Id.adapt("stealth/sneak_step");
    public static final Id ARCHITECT_GRAVITY_SHIFT = Id.adapt("architect/gravity_shift");

    private Kernels() {
    }
  }

  /** Sound events, as {@code <skill>.<name>}. */
  public static final class Sounds {
    public static final Id AGILITY_PHASE_THROUGH = Id.adapt("agility.phase_through");
    public static final Id AGILITY_ROLL = Id.adapt("agility.roll");
    public static final Id AGILITY_WALL_KICK = Id.adapt("agility.wall_kick");
    public static final Id AGILITY_WALL_SCRAPE = Id.adapt("agility.wall_scrape");
    public static final Id AXES_TRUNK_CRACK = Id.adapt("axes.trunk_crack");
    public static final Id AXES_TRUNK_LAND = Id.adapt("axes.trunk_land");
    public static final Id AXES_WHIRL = Id.adapt("axes.whirl");
    public static final Id CRAFTING_DECONSTRUCT = Id.adapt("crafting.deconstruct");
    public static final Id DISCOVERY_XP_SHIELD = Id.adapt("discovery.xp_shield");
    public static final Id EXCAVATION_TREASURE = Id.adapt("excavation.treasure");
    public static final Id NETHER_CRUST_STEP = Id.adapt("nether.crust_step");
    public static final Id NETHER_SKULL_WHISTLE = Id.adapt("nether.skull_whistle");
    public static final Id PICKAXE_QUENCH = Id.adapt("pickaxe.quench");
    public static final Id RANGED_HEAVY_THUNK = Id.adapt("ranged.heavy_thunk");
    public static final Id RANGED_RECOVER = Id.adapt("ranged.recover");
    public static final Id TRAGOUL_DRAIN = Id.adapt("tragoul.drain");
    public static final Id TRAGOUL_HEARTBEAT = Id.adapt("tragoul.heartbeat");
    public static final Id TRAGOUL_THORNS = Id.adapt("tragoul.thorns");
    public static final Id UNARMED_KNOCKOUT = Id.adapt("unarmed.knockout");
    public static final Id UNARMED_CATCH_SNAP = Id.adapt("unarmed.catch_snap");
    public static final Id UNARMED_PACK_CALL = Id.adapt("unarmed.pack_call");
    public static final Id UNARMED_PACK_POUNCE = Id.adapt("unarmed.pack_pounce");
    public static final Id UNARMED_PIERCE = Id.adapt("unarmed.pierce");

    private Sounds() {
    }
  }

  /** Screen effects every client knows. */
  public static final class ScreenEffects {
    public static final Id SCREEN_VIGNETTE = Id.adapt("screen/vignette");
    public static final Id SCREEN_EDGE_TINT = Id.adapt("screen/edge_tint");
    /** Soft dark edges for a burst of speed or a sudden move. */
    public static final Id SCREEN_RUSH = Id.adapt("screen/rush");
    /** Edges in the effect's colour for a lasting mood, such as a time field or a dome around the player. */
    public static final Id SCREEN_HAZE = Id.adapt("screen/haze");

    private ScreenEffects() {
    }
  }

  /** Data tags. */
  public static final class Tags {
    public static final Id TIME_EXEMPT = Id.adapt("time_exempt");

    private Tags() {
    }
  }

  /** Mob goal keys. */
  public static final class Goals {
    public static final Id BAIT_DECOY = Id.adapt("bait_decoy");

    private Goals() {
    }
  }
  private AdaptIds() {
  }
}
