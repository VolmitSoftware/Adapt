package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.AxeKernels;
import art.arcane.adapt.content.adaptation.blocking.GuardKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** What Axes declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class AxesDeclarations {
  /** Cues drawn by coded renderers on the client instead of from cue data. */
  private static final Set<Id> CODED = new LinkedHashSet<>();
  public static final Id SKILL = Id.adapt("axes");
  private static final List<Id> CUES = new ArrayList<>();

  public static final Id CUE_CHOP = Id.adapt("axes/chop");
  public static final Id CUE_IRIS_POP = coded("iris_pop");
  public static final Id CUE_ARMOR_BREAK = coded("armor_break");
  public static final Id CUE_HURLER_BITE = coded("hurler_bite");
  public static final Id CUE_STONE_PLATE = coded("stone_plate");
  public static final Id CUE_SHIELD_SPLIT = coded("shield_split");
  public static final Id CUE_BARK_PLATE = coded("bark_plate");
  public static final Id CUE_CHOP_CLIMB = coded("chop_climb");
  public static final Id CUE_TROPHY = coded("trophy");
  public static final Id CUE_CLEAVE_CUT = coded("cleave_cut");
  public static final Id CUE_LOG_SWAP = coded("log_swap");
  public static final Id CUE_DROP_FLY = coded("drop_fly");
  public static final Id CUE_OVERFLOW_THUD = coded("overflow_thud");
  public static final Id CUE_LEAF_SWEEP = coded("leaf_sweep");
  public static final Id CUE_CANOPY_CLEAR = coded("canopy_clear");
  public static final Id CUE_SUNDER_SHRED = coded("sunder_shred");
  public static final Id CUE_VEIN_BITE = coded("vein_bite");
  public static final Id CUE_STUMP_SETTLE = coded("stump_settle");
  public static final Id CUE_THROW_RELEASE = coded("throw_release");
  public static final Id CUE_THROW_TRAIL = coded("throw_trail");
  public static final Id CUE_THROW_HIT = coded("throw_hit");
  public static final Id CUE_AXE_SHATTER = coded("axe_shatter");
  public static final Id CUE_THROW_RETURN = coded("throw_return");
  public static final Id CUE_FLING_LAUNCH = coded("fling_launch");
  public static final Id CUE_FLING_IMPACT = coded("fling_impact");
  public static final Id CUE_FLING_HIT = coded("fling_hit");
  public static final Id CUE_FLING_RETURN = coded("fling_return");
  public static final Id CUE_FETCH_DELIVER = coded("fetch_deliver");
  public static final Id CUE_ORE_SPLIT = coded("ore_split");
  public static final Id CUE_RECOIL_PUFF = coded("recoil_puff");
  public static final Id CUE_SALVAGE_POP = coded("salvage_pop");
  public static final Id CUE_SILENT_STRIKE = coded("silent_strike");
  public static final Id CUE_LEAF_FALL = Id.adapt("axes/leaf_fall");
  public static final Id CUE_AXE_THROW = Id.adapt("axes/axe_throw");
  public static final Id CUE_CLEAVE = Id.adapt("axes/cleave");
  public static final Id CUE_GROUND_SMASH = Id.adapt("axes/ground_smash");
  public static final Id CUE_TIMBERFALL = Id.adapt("axes/timberfall");
  public static final Id CUE_WORLDSPLITTER = Id.adapt("axes/worldsplitter");
  public static final Id CUE_DIVE_LAND = Id.adapt("axes/dive_land");
  public static final Id CUE_BARK_SHED = Id.adapt("axes/bark_shed");
  public static final Id CUE_FOREST_KEEPER = Id.adapt("axes/forest_keeper");
  public static final Id CUE_SPLINTER_GUARD = cue("splinter_guard");
  public static final Id CUE_TIDEBOUND_RETURN = cue("tidebound_return");
  public static final Id CUE_VOID_TRAIL = cue("void_trail");
  public static final Id CUE_HOMING_TEAR = cue("homing_tear");
  public static final Id CUE_SPLINTER_BURST = cue("splinter_burst");
  public static final Id CUE_GRAVE_RICOCHET = cue("grave_ricochet");
  public static final Id CUE_SLOWING_CLOCK = cue("slowing_clock");
  public static final Id CUE_HATCHET_ROPE = cue("hatchet_rope");
  public static final Id CUE_RANGER_STREAK = cue("ranger_streak");
  public static final Id CUE_WITHERING_BITE = cue("withering_bite");
  public static final Id CUE_SOULFIRE_THROW = cue("soulfire_throw");
  public static final Id CUE_SLAG_BURST = cue("slag_burst");
  public static final Id CUE_SAPPERS_THROW = cue("sappers_throw");
  public static final Id CUE_CLOCK_RING = cue("clock_ring");
  public static final Id CUE_GOLEM_SLAM = cue("golem_slam");
  public static final Id CUE_RIPOSTE_GLINT = cue("riposte_glint");
  public static final Id CUE_BULWARK_RUSH = cue("bulwark_rush");
  public static final Id CUE_BARK_FLAKE = cue("bark_flake");
  public static final Id CUE_BONE_BARK = cue("bone_bark");
  public static final Id CUE_GROWTH_RING = cue("growth_ring");
  public static final Id CUE_BLOOD_ARC = cue("blood_arc");
  public static final Id CUE_HEAL_MOTES = cue("heal_motes");
  public static final Id CUE_WEAK_GRAIN = cue("weak_grain");
  public static final Id CUE_LONG_LOOK = cue("long_look");
  public static final Id CUE_HACKLES = cue("hackles");
  public static final Id CUE_JET_CLEAVE = cue("jet_cleave");
  public static final Id CUE_RED_ARC = cue("red_arc");
  public static final Id CUE_TEAR = cue("tear");
  public static final Id CUE_SUNDERED_BREW = cue("sundered_brew");
  public static final Id CUE_STEEPED_EDGE = cue("steeped_edge");
  public static final Id CUE_DRAWN_VENOM = cue("drawn_venom");
  public static final Id CUE_GREEN_SAP = cue("green_sap");
  public static final Id CUE_BRIAR_HAFT = cue("briar_haft");
  public static final Id CUE_UPROOT = cue("uproot");
  public static final Id CUE_RIVEN_EARTH = cue("riven_earth");
  public static final Id CUE_DRIFTWOOD = cue("driftwood");
  public static final Id CUE_SUNDERING_ARC = cue("sundering_arc");
  public static final Id CUE_SUNDERING_SHRED = cue("sundering_shred");
  public static final Id CUE_SUNDER_GOUGES = cue("sunder_gouges");
  public static final Id CUE_SALVAGE_PLATE = cue("salvage_plate");
  public static final Id CUE_SPARE_HATCHET = cue("spare_hatchet");
  public static final Id CUE_HONED_EDGE = cue("honed_edge");
  public static final Id CUE_RANGER_STRIKE = cue("ranger_strike");
  public static final Id CUE_SPLINTER_DRIVE = cue("splinter_drive");
  public static final Id CUE_FELLING_MARK = cue("felling_mark");
  public static final Id CUE_FELLING_DRIVE = cue("felling_drive");
  public static final Id CUE_BONE_PLATE_FORM = cue("bone_plate_form");
  public static final Id CUE_MOMENTUM_SMASH = cue("momentum_smash");
  public static final Id CUE_HEADLONG = cue("headlong");
  public static final Id CUE_TRANSPLANT = cue("transplant");
  public static final Id CUE_THROWN_WALL = cue("thrown_wall");
  public static final Id CUE_THROWLINE = cue("throwline");
  public static final Id CUE_AXE_AND_BOARD = cue("axe_and_board");
  public static final Id CUE_ARCANE_EDGE = cue("arcane_edge");
  public static final Id CUE_SPELLBARK = cue("spellbark");
  public static final Id CUE_INSCRIBED_GROUND = cue("inscribed_ground");
  public static final Id CUE_BARK_BOND = cue("bark_bond");
  public static final Id CUE_CARPENTERS_MEND = cue("carpenters_mend");
  public static final Id CUE_BLOOD_UP = cue("blood_up");
  public static final Id CUE_CULLING_THROW = cue("culling_throw");
  public static final Id CUE_BROUGHT_LOW = cue("brought_low");
  public static final Id CUE_MOMENTUM_STREAK = cue("momentum_streak");
  public static final Id CUE_MOMENTUM_BURST = cue("momentum_burst");
  public static final Id CUE_TIMBER_FLING = cue("timber_fling");
  public static final Id CUE_TIMBER_THUD = cue("timber_thud");
  public static final Id CUE_COUNTERWEIGHT_BRACE = cue("counterweight_brace");
  public static final Id CUE_COUNTERWEIGHT_RELEASE = cue("counterweight_release");

  public static final Id LAYER_BARK = LayerLook.declare(Id.adapt("axes/bark"), LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44).withCount());
  public static final Id LAYER_CARRIED = LayerLook.declare(Id.adapt("axes/carried"), LayerLook.item(LayerLook.Anchor.CHEST));
  public static final Id LAYER_DARK_EYES = LayerLook.declare(Id.adapt("axes/dark_eyes"), LayerLook.NONE);
  public static final Id LAYER_GRIP_GLOW = LayerLook.declare(Id.adapt("axes/grip_glow"), LayerLook.NONE);
  public static final Id LAYER_FLOW_PIPS = LayerLook.declare(Id.adapt("axes/flow_pips"), LayerLook.pips(0x9FE8FF));

  public static final Id BIND_GROUND_SMASH = Id.adapt("axes/ground_smash");

  /** Key bindings; each follows a vanilla action until the player rebinds it. */
  public static final class Bindings {
    public static final Binding GROUND_SMASH = Binding.builder(BIND_GROUND_SMASH, VanillaAction.SNEAK).category(SKILL)
        .gesture(Gesture.HOLD).owner(Id.adapt("axe/ground_smash"))
        .owner(BindingOwners.pair("axes", "pickaxe", AbilitySlot.FIRST))
        .owner(BindingOwners.pair("axes", "taming", AbilitySlot.SECOND)).build();

    private Bindings() {
    }
  }


  public static final Id KERNEL_HATCHET_TETHER = Id.adapt("axes/hatchet_tether");
  public static final Id KERNEL_BULWARK_RUSH = Id.adapt("axes/bulwark_rush");

  private static final MotionAbility HATCHET_TETHER = AxeKernels.anchorPull();
  private static final MotionAbility BULWARK_RUSH = GuardKernels.bashLunge();

  private AxesDeclarations() {
  }

  private static Id cue(String name) {
    Id id = Id.adapt("axes/" + name);
    CUES.add(id);
    return id;
  }

  /** A cue of this skill drawn by a coded renderer. */
  private static Id coded(String name) {
    Id id = Id.adapt("axes/" + name);
    CODED.add(id);
    return id;
  }

  private static CueSource source(Id cue) {
    return CueSource.renderer();
  }

  public static void declare(Declarations declarations) {
    Set<Id> declared = new HashSet<>();
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.THROWN_AXE, EntityKind.THROWN_ITEM,
        Id.minecraft("snowball")));
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.FELLED_TREE, EntityKind.THROWN_BLOCK,
        Id.minecraft("falling_block")));

    declarations.effect(AxeFidelity.BARK_HIDE);

    declarations.sound(new SoundDefinition(AdaptIds.Sounds.AXES_WHIRL, Id.minecraft("entity.player.attack.sweep")));

    for (Id cue : List.of(CUE_CHOP, CUE_LEAF_FALL, CUE_AXE_THROW, CUE_CLEAVE, CUE_GROUND_SMASH,
        CUE_TIMBERFALL, CUE_WORLDSPLITTER, CUE_DIVE_LAND, CUE_BARK_SHED, CUE_FOREST_KEEPER)) {
      declarations.cue(cue, source(cue));
      declared.add(cue);
    }
    for (Id cue : CUES) {
      declarations.cue(cue, source(cue));
      declared.add(cue);
    }

    for (Binding binding : List.of(Bindings.GROUND_SMASH)) {
      declarations.binding(binding);
    }

    declarations.motion(KERNEL_HATCHET_TETHER, HATCHET_TETHER);
    declarations.motion(KERNEL_BULWARK_RUSH, BULWARK_RUSH);

    for (Id cue : CODED) {
      if (declared.add(cue)) {
        declarations.cue(cue, CueSource.renderer());
      }
    }
    declarations.palette(new SkillPalette(SKILL, List.of(
        new SkillPalette.Swap(Id.minecraft("crit"), Id.adapt("woodchip"), null),
        new SkillPalette.Swap(Id.minecraft("block"), Id.adapt("woodchip"), null),
        new SkillPalette.Swap(Id.minecraft("sweep_attack"), Id.adapt("woodchip"), null),
        new SkillPalette.Swap(Id.minecraft("happy_villager"), Id.adapt("leaf_fall"), null),
        new SkillPalette.Swap(Id.minecraft("falling_dust"), Id.adapt("bark"), null),
        new SkillPalette.Swap(Id.minecraft("poof"), Id.adapt("sawdust"), null))));
  }
}
