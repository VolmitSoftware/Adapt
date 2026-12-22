package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.pickaxe.upgraded.ProspectorsCharge;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;


/** What Pickaxes declares: its binding, kernels, cues, sounds, palette and registered things. */
public final class PickaxesDeclarations {
  /** Cues drawn by coded renderers on the client instead of from cue data. */
  private static final Set<Id> CODED = new LinkedHashSet<>();
  public static final Id SKILL = Id.adapt("pickaxe");

  public static final Id CUE_CHISEL = coded("chisel");
  public static final Id CUE_VEIN = coded("vein");
  public static final Id CUE_AUTOSMELT = coded("autosmelt");
  public static final Id CUE_SPAWNER_LIFT = coded("spawner_lift");
  public static final Id CUE_SONAR = coded("sonar");
  public static final Id CUE_BORE = coded("bore");
  public static final Id CUE_BLAST = coded("blast");
  public static final Id CUE_STONE_CRUMBLE = coded("stone_crumble");
  public static final Id CUE_TUNNEL_BUILDER = coded("tunnel_builder");
  public static final Id CUE_ROCKSLIDE = coded("rockslide");
  public static final Id CUE_STONE_LISTENER = coded("stone_listener");
  public static final Id CUE_QUENCH_STRIKE = coded("quench_strike");
  public static final Id CUE_QUARRIED_WALL = coded("quarried_wall");
  public static final Id CUE_ORE_PLATE = coded("ore_plate");
  public static final Id CUE_CHARGE_FUSE = coded("charge_fuse");
  public static final Id CUE_DRY_HOLD = coded("dry_hold");
  public static final Id CUE_DRY_RELEASE = coded("dry_release");
  public static final Id CUE_DEEP_CORE = coded("deep_core");
  public static final Id CUE_MEND_SPARK = coded("mend_spark");
  public static final Id CUE_PACT_BAND = coded("pact_band");
  public static final Id CUE_POLISH_GLINT = coded("polish_glint");
  public static final Id CUE_REWIND = coded("rewind");
  public static final Id CUE_WHETSTONE = coded("whetstone");
  public static final Id CUE_PICK_POINT = coded("pick_point");
  public static final Id CUE_HAFTED_CLEAVE = coded("hafted_cleave");
  public static final Id CUE_TEAR_SWAP = coded("tear_swap");
  public static final Id CUE_FRACTURE = coded("fracture");
  public static final Id CUE_DEEPSLATE_DUST = coded("deepslate_dust");
  public static final Id CUE_SOFT_CRUMBS = coded("soft_crumbs");
  public static final Id CUE_SHROOM_MOTES = coded("shroom_motes");
  public static final Id CUE_BOOK_GLINT = coded("book_glint");
  public static final Id CUE_REGROW = coded("regrow");
  public static final Id CUE_GLOBE_POP = coded("globe_pop");
  public static final Id CUE_MUFFLE = coded("muffle");
  public static final Id CUE_SIEVE_PUFF = coded("sieve_puff");
  public static final Id CUE_TROPHY_BURST = coded("trophy_burst");
  public static final Id CUE_STONE_DUST_ARMS = coded("stone_dust_arms");
  public static final Id CUE_KNUCKLE_BURST = coded("knuckle_burst");
  public static final Id CUE_PLATES_SHATTER = coded("plates_shatter");
  public static final Id CUE_STONE_FLAKES = coded("stone_flakes");
  public static final Id CUE_ROCKHAMMER = coded("rockhammer");
  public static final Id CUE_BLOOD_THREAD = coded("blood_thread");
  public static final Id CUE_HEAL_THREAD = coded("heal_thread");
  public static final Id CUE_MEND_ARC = coded("mend_arc");
  public static final Id CUE_SLOT_HOP = coded("slot_hop");
  public static final Id CUE_ORB_STREAK = coded("orb_streak");
  public static final Id CUE_INGOT_PATCH = coded("ingot_patch");
  public static final Id CUE_BLOCK_MERGE = coded("block_merge");
  public static final Id CUE_ROCK_TRAIL = coded("rock_trail");
  public static final Id CUE_PICK_THROW = coded("pick_throw");
  public static final Id CUE_PILLAR_FELL = coded("pillar_fell");
  public static final Id CUE_CHIP_MEND = coded("chip_mend");
  public static final Id CUE_CHISEL_POP = coded("chisel_pop");
  public static final Id CUE_CHISEL_SEAL = coded("chisel_seal");
  public static final Id CUE_CHISEL_SCUFF = coded("chisel_scuff");
  public static final Id CUE_CHISEL_SHATTER = coded("chisel_shatter");
  public static final Id CUE_CHIP_POP = coded("chip_pop");
  public static final Id CUE_BORE_START = coded("bore_start");
  public static final Id CUE_BORE_HEAVE = coded("bore_heave");
  public static final Id CUE_BORE_CRUMB = coded("bore_crumb");
  public static final Id CUE_VEIN_CRUMB = coded("vein_crumb");
  public static final Id CUE_SHAFT_CRUMB = coded("shaft_crumb");
  public static final Id CUE_SPANWORK = coded("spanwork");
  public static final Id CUE_CUT_TO_PLAN = coded("cut_to_plan");
  public static final Id CUE_HIDDEN_VEIN = coded("hidden_vein");
  public static final Id CUE_LODE_RING = coded("lode_ring");
  public static final Id CUE_SPAWNER_SOUL = coded("spawner_soul");
  public static final Id CUE_SPAWNER_FIZZLE = coded("spawner_fizzle");
  public static final Id CUE_FUSE_SMOKE = coded("fuse_smoke");
  public static final Id CUE_SENSE_DRAW = coded("sense_draw");
  public static final Id CUE_SENSE_EMPTY = coded("sense_empty");
  public static final Id CUE_COST_FAIL = coded("cost_fail");
  public static final Id CUE_SMELT_GLINT = coded("smelt_glint");
  public static final Id CUE_QUARRY_SURGE = coded("quarry_surge");
  public static final Id CUE_PACT_SNAP = coded("pact_snap");
  public static final Id CUE_SKIN_STACK = coded("skin_stack");
  public static final Id CUE_SKIN_CAP = coded("skin_cap");
  public static final Id CUE_VEIN_CROWN = coded("vein_crown");
  public static final Id CUE_CRAGBITE = coded("cragbite");
  public static final Id CUE_TUNNEL_SPRINT = coded("tunnel_sprint");
  public static final Id CUE_PIT_SNAP = coded("pit_snap");
  public static final Id CUE_ROCKSLIDE_IMPACT = coded("rockslide_impact");
  public static final Id CUE_SEAM_HOOK = coded("seam_hook");
  public static final Id CUE_PACK_FULL = coded("pack_full");
  public static final Id CUE_SPAWNER_DROP = coded("spawner_drop");
  public static final Id CUE_GOLEM_SMELT = coded("golem_smelt");
  public static final Id CUE_ENDER_STOW = coded("ender_stow");
  public static final Id CUE_BORE_BUBBLES = coded("bore_bubbles");
  public static final Id CUE_ORB_GATHER = coded("orb_gather");
  public static final Id CUE_LLAMA_PACK = coded("llama_pack");
  public static final Id CUE_DEEP_SURVEY = coded("deep_survey");
  public static final Id CUE_MINERAL_NOTES = coded("mineral_notes");
  public static final Id CUE_CAVE_MAP = coded("cave_map");
  public static final Id CUE_SPARE_TOSS = coded("spare_toss");
  public static final Id CUE_BULWARK_BLOCK = coded("bulwark_block");
  public static final Id CUE_END_STONE_RUSH = coded("end_stone_rush");
  public static final Id CUE_SHARED_PACT = coded("shared_pact");
  public static final Id CUE_SHAFT_FALL = coded("shaft_fall");
  public static final Id CUE_SHAFT_LAND = coded("shaft_land");
  public static final Id CUE_TITAN_BORE = coded("titan_bore");
  public static final Id CUE_WARM_GRIP_BITE = coded("warm_grip_bite");
  public static final Id CUE_ETERNAL_MEND = coded("eternal_mend");
  public static final Id CUE_RUSH_TONIC = coded("rush_tonic");
  public static final Id CUE_BLACKDAMP = coded("blackdamp");
  public static final Id CUE_PHILTER_SKIN = coded("philter_skin");
  public static final Id CUE_HIGHWAY_BORE = coded("highway_bore");
  public static final Id CUE_HELLBLAST_CHARGE = coded("hellblast_charge");
  public static final Id CUE_HELLFORGE_PICK = coded("hellforge_pick");

  /** Prospector's Charge pressed against a face: a lit bundle whose {@code fuse} state burns down 0 to 3. */
  public static final CustomBlock.Definition<CustomBlock.Plain> CHARGE = CustomBlock
      .builder(AdaptIds.Blocks.CHARGE, Id.minecraft("tnt"))
      .temporary().unbreakableByOthers().noCollision().light(6).state("fuse", 4).build();

  public static final Id LAYER_STONE_PLATES = LayerLook.declare(Id.adapt("pickaxe/stone_plates"), LayerLook.tint(Id.minecraft("stone"), 0xCCB0B0B0).withCount());
  public static final Id LAYER_SLUNG_SHIELD = LayerLook.declare(Id.adapt("pickaxe/slung_shield"), LayerLook.item(LayerLook.Anchor.BACK));

  /**
   * Swap-hands with a pickaxe in the main hand, rebindable on the Adapt client; each holder's pair decides whether a
   * plain or a sneaking press is theirs. Kinetics, Stealth and Architect share swap-hands, so this one answers only with
   * a pickaxe held.
   */
  public static final Binding KEY = bind(Id.adapt("pickaxe/key"), VanillaAction.SWAP_HANDS, Gesture.PRESS,
      BindingOwners.pair("pickaxe", "axes", AbilitySlot.FIRST),
      BindingOwners.pair("pickaxe", "enchanting", AbilitySlot.SECOND),
      BindingOwners.pair("pickaxe", "excavation", AbilitySlot.THIRD),
      BindingOwners.pair("pickaxe", "golemancy", AbilitySlot.SECOND),
      BindingOwners.pair("pickaxe", "ranged", AbilitySlot.SECOND),
      BindingOwners.pair("pickaxe", "seaborne", AbilitySlot.FIRST),
      BindingOwners.pair("pickaxe", "stealth", AbilitySlot.SECOND),
      BindingOwners.pair("pickaxe", "tragoul", AbilitySlot.FIRST));

  public static final Id KERNEL_DROP_SHAFT = Id.adapt("pickaxe/drop_shaft");
  /**
   * Climbing a rock face: rises at the tuning's {@code climb} while jump is held, hangs while sneaking, and slides no
   * faster than {@code maxFall} otherwise, with fall distance kept at 0. The server checks the face every 2 ticks.
   */
  public static final Id KERNEL_CRAGBITE = Id.adapt("pickaxe/cragbite");
  /** Rising one block every {@code ticksPerBlock} ticks through a column the server clears ahead and refills below. */
  public static final Id KERNEL_UPBURROW = Id.adapt("pickaxe/upburrow");

  private static final MotionAbility DROP_SHAFT = AxeKernels.cushion();
  static final MotionAbility CRAGBITE = cragbite();
  static final MotionAbility UPBURROW = upburrow();

  private PickaxesDeclarations() {
  }

  private static Binding bind(Id id, VanillaAction follows, Gesture gesture, Id... owners) {
    Binding.Builder binding = Binding.builder(id, follows).category(SKILL).gesture(gesture)
        .nameKey("adapt.key." + id.path().replace('/', '_'));
    for (Id owner : owners) {
      binding.owner(owner);
    }
    return binding.build();
  }

  /** While the tuning's {@code active} is above 0 and a wall is within {@code reach}, the climb described on the id. */
  private static MotionAbility cragbite() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (tuning.scalar("active", 0D) <= 0D || body.wallContact(tuning.scalar("reach", 0.4D)).isEmpty()) {
        return MotionResult.pass(aged);
      }
      Vec3 velocity = body.velocity();
      if (input.down(VanillaAction.SNEAK)) {
        return MotionResult.act(aged, new Vec3(velocity.x(), 0D, velocity.z())).withGravity(0D).climbing(0D);
      }
      if (input.down(VanillaAction.JUMP)) {
        return MotionResult.act(aged, new Vec3(velocity.x(), tuning.scalar("climb", 0.2D), velocity.z())).withGravity(0D)
            .climbing(0D);
      }
      if (body.onGround()) {
        return MotionResult.pass(aged);
      }
      return MotionResult.act(aged, velocity).climbing(tuning.scalar("maxFall", 0.15D));
    };
  }

  /** While the tuning's {@code active} is above 0, a steady rise with gravity off, the column cleared by the server. */
  private static MotionAbility upburrow() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (tuning.scalar("active", 0D) <= 0D) {
        return MotionResult.pass(aged);
      }
      double rise = 1D / Math.max(1D, tuning.scalar("ticksPerBlock", 3D));
      return MotionResult.act(aged, new Vec3(0D, rise, 0D)).withGravity(0D).climbing(0D);
    };
  }

  /** A cue of this skill drawn by a coded renderer. */
  private static Id coded(String name) {
    Id id = Id.adapt("pickaxe/" + name);
    CODED.add(id);
    return id;
  }

  private static CueSource source(Id cue) {
    return CODED.contains(cue) ? CueSource.renderer() : CueSource.data();
  }

  public static void declare(Declarations declarations) {
    declarations.item(ProspectorsCharge.ITEM);
    Set<Id> declared = new HashSet<>();
    declarations.effect(CustomEffect.builder(AdaptIds.Effects.STONE_SKIN, Id.minecraft("resistance"))
        .category(EffectCategory.BENEFICIAL)
        .color(new Rgb(128, 128, 128))
        .build());

    declarations.block(CHARGE);
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.PICKAXE_QUENCH, Id.minecraft("block.lava.extinguish")));

    for (Id cue : List.of(CUE_CHISEL, CUE_VEIN, CUE_AUTOSMELT, CUE_SPAWNER_LIFT, CUE_SONAR, CUE_BORE, CUE_BLAST,
        CUE_STONE_CRUMBLE, CUE_TUNNEL_BUILDER, CUE_ROCKSLIDE,
        CUE_STONE_LISTENER, CUE_QUENCH_STRIKE)) {
      declarations.cue(cue, source(cue));
      declared.add(cue);
    }

    declarations.binding(KEY);
    declarations.motion(KERNEL_DROP_SHAFT, DROP_SHAFT);
    declarations.motion(KERNEL_CRAGBITE, CRAGBITE);
    declarations.motion(KERNEL_UPBURROW, UPBURROW);

    for (Id cue : CODED) {
      if (declared.add(cue)) {
        declarations.cue(cue, CueSource.renderer());
      }
    }
    declarations.palette(new SkillPalette(SKILL, List.of(
        new SkillPalette.Swap(Id.minecraft("crit"), Id.adapt("rock_chip"), null),
        new SkillPalette.Swap(Id.minecraft("block"), Id.adapt("rock_chip"), null),
        new SkillPalette.Swap(Id.minecraft("wax_on"), Id.adapt("ore_glint"), null),
        new SkillPalette.Swap(Id.minecraft("wax_off"), Id.adapt("ore_glint"), null),
        new SkillPalette.Swap(Id.minecraft("glow"), Id.adapt("ore_glint"), null),
        new SkillPalette.Swap(Id.minecraft("flame"), Id.adapt("ember"), null),
        new SkillPalette.Swap(Id.minecraft("lava"), Id.adapt("ember"), null),
        new SkillPalette.Swap(Id.minecraft("electric_spark"), Id.adapt("forge_spark"), null))));
  }
}
