package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.seaborrne.upgraded.TideShrine;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** What Seaborne declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class SeaborneDeclarations {
  /** Cues drawn by coded renderers on the client instead of from cue data. */
  private static final Set<Id> CODED = new LinkedHashSet<>();
  public static final Id SKILL = Id.adapt("seaborne");

  /** Cues, as {@code adapt:seaborne/<name>}. */
  public static final class Cues {
    public static final Id SWIM = id("swim");
    public static final Id BLOOD_RETURN = coded("blood_return");
    public static final Id INK_TRAIL = coded("ink_trail");
    public static final Id STORM_BITE = coded("storm_bite");
    public static final Id THUNDER_FIST = coded("thunder_fist");
    public static final Id TIDE_MEND = coded("tide_mend");
    public static final Id CATCH_FLY = coded("catch_fly");
    public static final Id MUD_CLOUD = coded("mud_cloud");
    public static final Id CHUM_SINK = coded("chum_sink");
    public static final Id PIER_DRIVER = coded("pier_driver");
    public static final Id CORAL_GROW = coded("coral_grow");
    public static final Id CRACK_BUBBLES = coded("crack_bubbles");
    public static final Id AIR_RISE = coded("air_rise");
    public static final Id BRINE_DROPS = coded("brine_drops");
    public static final Id SONAR_TRIDENT = coded("sonar_trident");
    public static final Id TIDE_OF_KNOWLEDGE = coded("tide_of_knowledge");
    public static final Id TAUGHT_TINES = coded("taught_tines");
    public static final Id FLOODGATE = coded("floodgate");
    public static final Id RAIN_FEED = coded("rain_feed");
    public static final Id SHELL_THICKEN = coded("shell_thicken");
    public static final Id TIDE_SPIRAL = coded("tide_spiral");
    public static final Id BRINE_SHEEN = coded("brine_sheen");
    public static final Id LUCKY_BITE = coded("lucky_bite");
    public static final Id ARROW_RETURN = coded("arrow_return");
    public static final Id MASONS_TRIDENT = coded("masons_trident");
    public static final Id SURFACE_GASP = coded("surface_gasp");
    public static final Id DIVE_SEAL = coded("dive_seal");
    public static final Id BREATH_COLUMN = coded("breath_column");
    public static final Id TURTLE_DIVE = coded("turtle_dive");
    public static final Id TURTLE_COUNTER = coded("turtle_counter");
    public static final Id GRACE_ENTRY = coded("grace_entry");
    public static final Id GRACE_TRAIL = coded("grace_trail");
    public static final Id FISH_NUDGE = coded("fish_nudge");
    public static final Id DOLPHIN_RUSH = coded("dolphin_rush");
    public static final Id POD_BOND = coded("pod_bond");
    public static final Id CAT_GIFT = coded("cat_gift");
    public static final Id CORAL_BLOOM = coded("coral_bloom");
    public static final Id CORAL_SET = coded("coral_set");
    public static final Id WARD_RAISE = coded("ward_raise");
    public static final Id WARD_BURST = coded("ward_burst");
    public static final Id SHRINE_BOUNDS = coded("shrine_bounds");
    public static final Id FORTUNE_SHIMMER = coded("fortune_shimmer");
    public static final Id FORTUNE_CATCH = coded("fortune_catch");
    public static final Id WRECK_SALVAGE = coded("wreck_salvage");
    public static final Id TRIDENT_WAKE = coded("trident_wake");
    public static final Id TRIDENT_STRIKE = coded("trident_strike");
    public static final Id SEEK_STRIKE = coded("seek_strike");
    public static final Id HARPOON_REEL = coded("harpoon_reel");
    public static final Id PIN_SNAG = coded("pin_snag");
    public static final Id ORE_STRIKE = coded("ore_strike");
    public static final Id STEAM_BURST = coded("steam_burst");
    public static final Id POTION_COAT = coded("potion_coat");
    public static final Id LANCE_IMPACT = coded("lance_impact");
    public static final Id JET_PUNCH_IMPACT = coded("jet_punch_impact");
    public static final Id RAIN_DILUTION = coded("rain_dilution");
    public static final Id TIPPED_SPLASH = coded("tipped_splash");
    public static final Id CLOUDBURST = coded("cloudburst");
    public static final Id MAELSTROM_SURGE = coded("maelstrom_surge");
    public static final Id STORM_DASH = coded("storm_dash");
    public static final Id STORM_DASH_TRAIL = coded("storm_dash_trail");
    public static final Id JAVELIN_RUN = coded("javelin_run");
    public static final Id SKY_CURRENT = coded("sky_current");
    public static final Id LAVA_HAUL = coded("lava_haul");
    public static final Id STORM_CHARGE = coded("storm_charge");
    public static final Id SUNDER_SHRED = coded("sunder_shred");
    public static final Id RIFT_EXIT = coded("rift_exit");
    public static final Id BRINE_FILM = coded("brine_film");
    public static final Id INK_CLOUD = coded("ink_cloud");
    public static final Id STORMLORD_SOAK = coded("stormlord_soak");
    public static final Id TIMBER_TIDE = coded("timber_tide");
    public static final Id BREACH_BURST = coded("breach_burst");
    public static final Id STORM_HATCHET = coded("storm_hatchet");
    public static final Id ECHO_STRIKE = coded("echo_strike");
    public static final Id GUTTING_CUT = coded("gutting_cut");
    public static final Id SALVAGE_MEND = coded("salvage_mend");
    public static final Id DROWNED_SIPHON = coded("drowned_siphon");
    public static final Id SPADE_SPRAY = coded("spade_spray");
    public static final Id RIPTIDE_MUSTER = coded("riptide_muster");
    public static final Id HARPOON_TRAIL = coded("harpoon_trail");
    public static final Id GUST_TRIDENT = coded("gust_trident");
    public static final Id CURSED_INK = coded("cursed_ink");
    public static final Id THUNDER_PYRE = coded("thunder_pyre");
    public static final Id BOSUNS_HEAVE = coded("bosuns_heave");
    public static final Id TRIDENT_GUARD = coded("trident_guard");
    public static final Id SPRAY_SHIELD = coded("spray_shield");
    public static final Id LIGHTNING_ROD = coded("lightning_rod");
    public static final Id DOLPHIN_KICK = id("dolphin_kick");
    public static final Id TIDE_DASH = id("tide_dash");
    public static final Id JET = id("jet");
    public static final Id RECALL = id("recall");
    public static final Id STORM = id("storm");
    public static final Id SALVAGE = id("salvage");
    public static final Id TIDE_SHRINE = id("tide_shrine");
    public static final Id BREACH = id("breach");
    public static final Id ECHO_TRIDENT = id("echo_trident");
    public static final Id FROZEN_BOLT = id("frozen_bolt");
    public static final Id LAVA_JET = id("lava_jet");
    public static final Id LAVA_BOBBER = coded("lava_bobber");
    public static final Id LAVA_CATCH = coded("lava_catch");
    public static final Id PEARL_RIDE = id("pearl_ride");
    public static final Id QUENCH = id("quench");
    public static final Id RIFT_HOOK = id("rift_hook");
    public static final Id RIPTIDE_CUT = id("riptide_cut");
    public static final Id SEEK_LINE = id("seek_line");
    public static final Id HARPOON = id("harpoon");
    public static final Id TIPPED_TRIDENT = id("tipped_trident");
    public static final Id UNDERTOW_HOUR = id("undertow_hour");
    public static final Id KELP_GARDEN = id("kelp_garden");
    public static final Id JET_DECOY = id("jet_decoy");

    private Cues() {
    }
  }

  /** Static render layers on players and mobs. */
  public static final class Layers {
    public static final Id WATER_SHELL = LayerLook.declare(id("water_shell"), LayerLook.tint(Id.minecraft("water_still"), 0x993F76E4));
    public static final Id SUNDER_CRACK = LayerLook.declare(id("sunder_crack"), LayerLook.ARMOR_CRACK);
    public static final Id POD = LayerLook.declare(id("pod"), LayerLook.NONE);
    public static final Id CHARGED = LayerLook.declare(id("charged"), LayerLook.NONE);

    private Layers() {
    }
  }

  /** Movement kernels. */
  public static final class Kernels {
    public static final Id HYDRO_JET = id("hydro_jet");
    public static final Id TIDE_DASH = id("tide_dash");
    public static final Id DOLPHIN_KICK = id("dolphin_kick");
    public static final Id SWIM = id("swim");
    public static final Id BREACH_LEAP = id("breach_leap");

    private Kernels() {
    }
  }

  /** Key bindings; each follows a vanilla action until the player rebinds it. */
  public static final class Bindings {
    private static final Id HYDRO_JET_ADAPTATION = Id.adapt("seaborne/hydro_jet");
    private static final Id TIDECALLER = Id.adapt("seaborne/tidecaller");
    private static final Id SPEED = Id.adapt("seaborne/speed");
    private static final Id MAELSTROM = Id.adapt("seaborne/upgrade/maelstrom");

    public static final Binding HYDRO_JET = Binding.builder(id("hydro_jet"), VanillaAction.SNEAK)
        .category(SKILL).owner(HYDRO_JET_ADAPTATION).owner(MAELSTROM)
        .owner(BindingOwners.pair("seaborne", "agility", AbilitySlot.FIRST)).owner(BindingOwners.pair("seaborne", "blocking", AbilitySlot.FIRST))
        .owner(BindingOwners.pair("seaborne", "brewing", AbilitySlot.THIRD)).owner(BindingOwners.pair("seaborne", "excavation", AbilitySlot.FIRST))
        .owner(BindingOwners.pair("seaborne", "kinetics", AbilitySlot.FIRST)).owner(BindingOwners.pair("seaborne", "nether", AbilitySlot.SECOND))
        .owner(BindingOwners.pair("seaborne", "stealth", AbilitySlot.SECOND)).owner(BindingOwners.pair("seaborne", "swords", AbilitySlot.FIRST))
        .owner(BindingOwners.pair("seaborne", "unarmed", AbilitySlot.FIRST)).build();
    public static final Binding TIDE_DASH = Binding.builder(id("tide_dash"), VanillaAction.SNEAK)
        .category(SKILL).owner(TIDECALLER).build();
    public static final Binding DOLPHIN_KICK = Binding.builder(id("dolphin_kick"), VanillaAction.SPRINT)
        .category(SKILL).owner(SPEED).build();
    public static final Binding TIDE_MEDITATION = Binding.builder(id("tide_meditation"), VanillaAction.SNEAK)
        .category(SKILL).gesture(Gesture.HOLD).owner(BindingOwners.pair("seaborne", "unarmed", AbilitySlot.THIRD)).build();

    private Bindings() {
    }
  }

  /** Leviathan's shrine: a placed block with its own model and a breathable dome around it. */
  public static final CustomBlock.Definition<CustomBlock.Plain> TIDE_SHRINE = CustomBlock.builder(
          AdaptIds.Blocks.TIDE_SHRINE, Id.minecraft("sea_lantern"))
      .light(15).build();
  public static final CustomEffect.Definition TIDE_SIGHT = CustomEffect.builder(AdaptIds.Effects.TIDE_SIGHT,
          Id.minecraft("night_vision"))
      .category(EffectCategory.BENEFICIAL).color(Rgb.of(0x3FB6C8)).build();
  public static final CustomEffect.Definition BITTEN_LUCK = CustomEffect.builder(AdaptIds.Effects.BITTEN_LUCK,
          Id.minecraft("luck"))
      .category(EffectCategory.BENEFICIAL).color(Rgb.of(0x59C27A)).build();

  private SeaborneDeclarations() {
  }

  /** A cue of this skill drawn by a coded renderer. */
  private static Id coded(String name) {
    Id id = Id.adapt("seaborne/" + name);
    CODED.add(id);
    return id;
  }

  private static CueSource source(Id cue) {
    return CueSource.renderer();
  }

  public static void declare(Declarations declarations) {
    declarations.item(TideShrine.ITEM);
    Set<Id> declared = new HashSet<>();
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.TIDE_DOME, EntityKind.FIELD,
        Id.minecraft("area_effect_cloud")));
    declarations.block(TIDE_SHRINE);
    declarations.effect(TIDE_SIGHT);
    declarations.effect(BITTEN_LUCK);
    declarations.binding(Bindings.HYDRO_JET);
    declarations.binding(Bindings.TIDE_DASH);
    declarations.binding(Bindings.DOLPHIN_KICK);
    declarations.binding(Bindings.TIDE_MEDITATION);
    declarations.motion(Kernels.HYDRO_JET, SeaborneKernels.hydroJet(Bindings.HYDRO_JET.id(), Cues.JET, Cues.LAVA_JET));
    declarations.motion(Kernels.TIDE_DASH, SeaborneKernels.tideDash(Bindings.TIDE_DASH.id(), Cues.TIDE_DASH));
    declarations.motion(Kernels.DOLPHIN_KICK, SeaborneKernels.dolphinKick(Bindings.DOLPHIN_KICK.id(),
        Cues.DOLPHIN_KICK));
    declarations.motion(Kernels.SWIM, SeaborneKernels.swim());
    declarations.motion(Kernels.BREACH_LEAP, SeaborneKernels.breachLeap(Cues.BREACH));
    for (Id cue : List.of(Cues.SWIM, Cues.DOLPHIN_KICK, Cues.TIDE_DASH, Cues.JET, Cues.RECALL,
        Cues.STORM, Cues.SALVAGE, Cues.BREACH, Cues.ECHO_TRIDENT, Cues.FROZEN_BOLT,
        Cues.LAVA_JET, Cues.LAVA_BOBBER, Cues.PEARL_RIDE, Cues.QUENCH, Cues.RIFT_HOOK,
        Cues.RIPTIDE_CUT, Cues.SEEK_LINE, Cues.HARPOON, Cues.TIPPED_TRIDENT, Cues.UNDERTOW_HOUR,Cues.KELP_GARDEN,
        Cues.JET_DECOY)) {
      declarations.cue(cue, source(cue));
      declared.add(cue);
    }
    declarations.cue(Cues.TIDE_SHRINE, CueSource.renderer().registered());
    declared.add(Cues.TIDE_SHRINE);
    for (Id cue : CODED) {
      if (declared.add(cue)) {
        declarations.cue(cue, CueSource.renderer());
      }
    }
    declarations.palette(palette());
  }

  /** Seaborne's particles in place of the vanilla ones its effects emit. */
  public static SkillPalette palette() {
    return new SkillPalette(SKILL, List.of(
        swap("bubble", AdaptParticles.BUBBLE_STREAM.type()),
        swap("bubble_column_up", AdaptParticles.BUBBLE_STREAM.type()),
        swap("bubble_pop", AdaptParticles.BUBBLE_STREAM.type()),
        swap("splash", AdaptParticles.TIDE_GLINT.type()),
        swap("dripping_water", AdaptParticles.TIDE_GLINT.type()),
        swap("falling_water", AdaptParticles.TIDE_GLINT.type()),
        swap("rain", AdaptParticles.TIDE_GLINT.type()),
        swap("nautilus", AdaptParticles.TIDE_GLINT.type()),
        swap("glow", AdaptParticles.TIDE_GLINT.type()),
        swap("squid_ink", AdaptParticles.INK.type()),
        swap("glow_squid_ink", AdaptParticles.INK.type()),
        swap("electric_spark", AdaptParticles.SHOCK_ARC.type()),
        swap("dolphin", AdaptParticles.BUBBLE_STREAM.type())));
  }

  private static SkillPalette.Swap swap(String vanilla, Id particle) {
    return new SkillPalette.Swap(Id.minecraft(vanilla), particle, null);
  }

  private static Id id(String name) {
    return Id.adapt("seaborne/" + name);
  }
}
