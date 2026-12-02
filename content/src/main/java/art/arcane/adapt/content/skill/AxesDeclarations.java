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
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.motion.ImpulseSpec;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionKernels;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.AxeKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.data.DataCodecs;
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
  public static final Id CUE_MILL_SPLIT = coded("mill_split");
  public static final Id CUE_CHARRED_BARK = coded("charred_bark");
  public static final Id CUE_GLINT_WIPE = coded("glint_wipe");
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
  public static final Id CUE_BRIDGE_SETTLE = coded("bridge_settle");
  public static final Id CUE_DIVE_RIM = coded("dive_rim");
  public static final Id CUE_FETCH_DELIVER = coded("fetch_deliver");
  public static final Id CUE_ORE_SPLIT = coded("ore_split");
  public static final Id CUE_RECOIL_PUFF = coded("recoil_puff");
  public static final Id CUE_SALVAGE_POP = coded("salvage_pop");
  public static final Id CUE_SILENT_STRIKE = coded("silent_strike");
  public static final Id CUE_WRECK_RING = coded("wreck_ring");
  public static final Id CUE_FELL = Id.adapt("axes/fell");
  public static final Id CUE_LEAF_FALL = Id.adapt("axes/leaf_fall");
  public static final Id CUE_AXE_THROW = Id.adapt("axes/axe_throw");
  public static final Id CUE_CLEAVE = Id.adapt("axes/cleave");
  public static final Id CUE_GROUND_SMASH = Id.adapt("axes/ground_smash");
  public static final Id CUE_TIMBERFALL = Id.adapt("axes/timberfall");
  public static final Id CUE_WORLDSPLITTER = Id.adapt("axes/worldsplitter");
  public static final Id CUE_DIVE_LAND = Id.adapt("axes/dive_land");
  public static final Id CUE_BARK_SHED = Id.adapt("axes/bark_shed");
  public static final Id CUE_FOREST_KEEPER = Id.adapt("axes/forest_keeper");
  public static final Id CUE_TIMBER_FRAME = Id.adapt("axes/timber_frame");
  public static final Id CUE_BOARD_CATCH = cue("board_catch");
  public static final Id CUE_LINKED_THROW = cue("linked_throw");
  public static final Id CUE_SOUL_TETHER = cue("soul_tether");
  public static final Id CUE_TIDEBOUND_RETURN = cue("tidebound_return");
  public static final Id CUE_VOID_TRAIL = cue("void_trail");
  public static final Id CUE_HOMING_TEAR = cue("homing_tear");
  public static final Id CUE_SPLINTER_BURST = cue("splinter_burst");
  public static final Id CUE_WIND_RING = cue("wind_ring");
  public static final Id CUE_BOUNCE = cue("bounce");
  public static final Id CUE_GRAVE_RICOCHET = cue("grave_ricochet");
  public static final Id CUE_SLOWING_CLOCK = cue("slowing_clock");
  public static final Id CUE_HATCHET_ROPE = cue("hatchet_rope");
  public static final Id CUE_BORROWED_EDGE = cue("borrowed_edge");
  public static final Id CUE_BOOK_FLUTTER = cue("book_flutter");
  public static final Id CUE_RANGER_STREAK = cue("ranger_streak");
  public static final Id CUE_EDGE_FIRE = cue("edge_fire");
  public static final Id CUE_EDGE_KNOCKBACK = cue("edge_knockback");
  public static final Id CUE_EDGE_SHARP = cue("edge_sharp");
  public static final Id CUE_EDGE_HOLY = cue("edge_holy");
  public static final Id CUE_EDGE_LOOT = cue("edge_loot");
  public static final Id CUE_EMBER_TRAIL = cue("ember_trail");
  public static final Id CUE_CINDER_WAVE = cue("cinder_wave");
  public static final Id CUE_DIRT_RIPPLE = cue("dirt_ripple");
  public static final Id CUE_CLOCK_RING = cue("clock_ring");
  public static final Id CUE_GOLEM_SLAM = cue("golem_slam");
  public static final Id CUE_REBOUND = cue("rebound");
  public static final Id CUE_RIPOSTE_GLINT = cue("riposte_glint");
  public static final Id CUE_PLATE_TO_SHIELD = cue("plate_to_shield");
  public static final Id CUE_BARK_FLAKE = cue("bark_flake");
  public static final Id CUE_BONE_BARK = cue("bone_bark");
  public static final Id CUE_GROWTH_RING = cue("growth_ring");
  public static final Id CUE_DUST_TRAIL = cue("dust_trail");
  public static final Id CUE_BLOOD_ARC = cue("blood_arc");
  public static final Id CUE_HEAL_MOTES = cue("heal_motes");
  public static final Id CUE_CLEARING_RING = cue("clearing_ring");
  public static final Id CUE_JET_CLEAVE = cue("jet_cleave");
  public static final Id CUE_RED_ARC = cue("red_arc");
  public static final Id CUE_TEAR = cue("tear");
  public static final Id CUE_BLOOD_GROUND_TRAIL = cue("blood_ground_trail");
  public static final Id CUE_BROKEN_BREW = cue("broken_brew");
  public static final Id CUE_GREYED_BREW = cue("greyed_brew");
  public static final Id CUE_POLLARD_SWEEP = cue("pollard_sweep");
  public static final Id CUE_STUMP_LIFT = cue("stump_lift");
  public static final Id CUE_SAP_FULL = cue("sap_full");
  public static final Id CUE_BARK_KICK = cue("bark_kick");
  public static final Id CUE_DRIFTWOOD = cue("driftwood");
  public static final Id CUE_FOREST_SHIMMER = cue("forest_shimmer");

  public static final Id LAYER_SUNDER = LayerLook.declare(Id.adapt("axes/sunder"), LayerLook.crack(LayerLook.Anchor.CHEST));
  public static final Id LAYER_BARK = LayerLook.declare(Id.adapt("axes/bark"), LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44).withCount());
  public static final Id LAYER_GUARD_NOTCH = LayerLook.declare(Id.adapt("axes/guard_notch"), LayerLook.pips(0xE8C15A));
  public static final Id LAYER_CARRIED = LayerLook.declare(Id.adapt("axes/carried"), LayerLook.item(LayerLook.Anchor.CHEST));
  public static final Id LAYER_DARK_EYES = LayerLook.declare(Id.adapt("axes/dark_eyes"), LayerLook.crack(LayerLook.Anchor.HEAD));
  public static final Id LAYER_GRIP_GLOW = LayerLook.declare(Id.adapt("axes/grip_glow"), LayerLook.aura(0x7FFFD4));
  public static final Id LAYER_ROOTED = LayerLook.declare(Id.adapt("axes/rooted"), LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44));
  public static final Id LAYER_BARK_KNUCKLES = LayerLook.declare(Id.adapt("axes/bark_knuckles"), LayerLook.pips(0x8A6A44));
  public static final Id LAYER_UNWRITTEN = LayerLook.declare(Id.adapt("axes/unwritten"), LayerLook.pips(0x3F5FE0));
  public static final Id LAYER_FLOW_PIPS = LayerLook.declare(Id.adapt("axes/flow_pips"), LayerLook.pips(0x9FE8FF));

  public static final Id BIND_THROW = Id.adapt("axes/throw");
  public static final Id BIND_GROUND_SMASH = Id.adapt("axes/ground_smash");
  public static final Id BIND_HATCHET_TETHER = Id.adapt("axes/hatchet_tether");

  /** Key bindings; each follows a vanilla action until the player rebinds it. */
  public static final class Bindings {
    public static final Binding GROUND_SMASH = Binding.builder(BIND_GROUND_SMASH, VanillaAction.SNEAK).category(SKILL)
        .gesture(Gesture.HOLD).owner(Id.adapt("axe/ground_smash")).owner(BindingOwners.pair("axes", "nether", AbilitySlot.SECOND))
        .owner(BindingOwners.pair("axes", "hunter", AbilitySlot.SECOND)).owner(BindingOwners.pair("axes", "agility", AbilitySlot.FIRST))
        .owner(BindingOwners.pair("axes", "blocking", AbilitySlot.FIRST)).owner(BindingOwners.pair("axes", "excavation", AbilitySlot.SECOND))
        .owner(BindingOwners.pair("axes", "pickaxe", AbilitySlot.FIRST)).owner(BindingOwners.pair("axes", "taming", AbilitySlot.SECOND))
        .owner(BindingOwners.pair("axes", "golemancy", AbilitySlot.FIRST)).owner(BindingOwners.pair("axes", "chronos", AbilitySlot.FIRST))
        .owner(BindingOwners.pair("axes", "kinetics", AbilitySlot.SECOND)).build();
    public static final Binding HATCHET_TETHER = Binding.builder(BIND_HATCHET_TETHER, VanillaAction.USE).category(SKILL)
        .owner(BindingOwners.pair("axes", "agility", AbilitySlot.SECOND)).build();
    public static final Binding CHOP = Binding.builder(Id.adapt("axes/chop"), VanillaAction.USE).category(SKILL)
        .owner(Id.adapt("axe/chop")).owner(BindingOwners.pair("axes", "rift", AbilitySlot.SECOND)).build();
    public static final Binding VEINMINE = Binding.builder(Id.adapt("axes/veinmine"), VanillaAction.SNEAK).category(SKILL)
        .gesture(Gesture.HOLD).owner(Id.adapt("axe/wood_veinminer")).owner(Id.adapt("axe/leaf_veinminer"))
        .owner(Id.adapt("axes/upgrade/timberfall")).owner(Id.adapt("axe/iris_feller"))
        .owner(BindingOwners.pair("axes", "nether", AbilitySlot.FIRST)).owner(BindingOwners.pair("axes", "stealth", AbilitySlot.SECOND)).build();
    public static final Binding POLLARD_CUT = Binding.builder(Id.adapt("axes/pollard_cut"), VanillaAction.ATTACK)
        .category(SKILL).owner(BindingOwners.pair("axes", "herbalism", AbilitySlot.THIRD)).build();

    private Bindings() {
    }
  }


  /** Glass bottle filling with sap; the data is how many logs have gone into it. */
  public static final CustomItem.Definition<Integer> SAP_BOTTLE =
      CustomItem.builder(AdaptIds.Items.SAP_BOTTLE, Id.minecraft("glass_bottle"), DataCodecs.INT, 0).build();

  public static final Id KERNEL_FELLING_DIVE = Id.adapt("axes/felling_dive");
  public static final Id KERNEL_HATCHET_TETHER = Id.adapt("axes/hatchet_tether");
  public static final Id KERNEL_RECOIL_THROW = Id.adapt("axes/recoil_throw");

  private static final MotionAbility FELLING_DIVE = AxeKernels.dive(BIND_GROUND_SMASH, CUE_DIVE_LAND);
  private static final MotionAbility HATCHET_TETHER = AxeKernels.pull(BIND_HATCHET_TETHER);
  private static final MotionAbility RECOIL_THROW = MotionKernels.impulseOnInput(
      new ImpulseSpec(BIND_THROW, -0.8D, 0.15D, ImpulseSpec.Where.AIR, 10, 1, null));

  private AxesDeclarations() {
  }

  private static Id cue(String name) {
    Id id = Id.adapt("axes/" + name);
    CUES.add(id);
    return id;
  }

  /** The hit cue for one enchantment a Borrowed Edge throw carries. */
  public static Id edgeHit(Id enchantment) {
    return switch (enchantment.path()) {
      case "fire_aspect" -> CUE_EDGE_FIRE;
      case "knockback" -> CUE_EDGE_KNOCKBACK;
      case "smite", "bane_of_arthropods" -> CUE_EDGE_HOLY;
      case "looting" -> CUE_EDGE_LOOT;
      default -> CUE_EDGE_SHARP;
    };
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

    declarations.item(SAP_BOTTLE);
    declarations.effect(AxeFidelity.BARK_HIDE);

    declarations.sound(new SoundDefinition(AdaptIds.Sounds.AXES_TRUNK_CRACK, Id.minecraft("block.wood.break")));
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.AXES_TRUNK_LAND, Id.minecraft("entity.ravager.stunned")));
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.AXES_WHIRL, Id.minecraft("entity.player.attack.sweep")));

    for (Id cue : List.of(CUE_CHOP, CUE_FELL, CUE_LEAF_FALL, CUE_AXE_THROW, CUE_CLEAVE, CUE_GROUND_SMASH,
        CUE_TIMBERFALL, CUE_WORLDSPLITTER, CUE_DIVE_LAND, CUE_BARK_SHED, CUE_FOREST_KEEPER, CUE_TIMBER_FRAME)) {
      declarations.cue(cue, source(cue));
      declared.add(cue);
    }
    for (Id cue : CUES) {
      declarations.cue(cue, source(cue));
      declared.add(cue);
    }

    for (Binding binding : List.of(Bindings.GROUND_SMASH, Bindings.HATCHET_TETHER, Bindings.CHOP,
        Bindings.VEINMINE, Bindings.POLLARD_CUT)) {
      declarations.binding(binding);
    }

    declarations.motion(KERNEL_FELLING_DIVE, FELLING_DIVE);
    declarations.motion(KERNEL_HATCHET_TETHER, HATCHET_TETHER);
    declarations.motion(KERNEL_RECOIL_THROW, RECOIL_THROW);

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
