package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsKernels;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** What Kinetics declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class KineticsDeclarations {
  private static final List<Id> CUES = List.of(
      KineticsMotionIds.CUE_MOON_HOP, KineticsMotionIds.CUE_BOUNCE, KineticsMotionIds.CUE_CUSHION,
      KineticsMotionIds.CUE_SKATE, KineticsMotionIds.CUE_SKATE_BRAKE, KineticsMotionIds.CUE_DIVE,
      KineticsMotionIds.CUE_HANG, KineticsMotionIds.CUE_MASS_SHIFT, KineticsMotionIds.CUE_PLANTED,
      KineticsMotionIds.CUE_METEOR, KineticsMotionIds.CUE_WINDBURST, KineticsMotionIds.CUE_BRACE,
      KineticsMotionIds.CUE_SPRING, KineticsMotionIds.CUE_REACH_ARC, KineticsMotionIds.CUE_CHARGE,
      KineticsMotionIds.CUE_LUNGE, KineticsMotionIds.CUE_HOOF_IMPACT, KineticsMotionIds.CUE_DEAD_ZONE,
      KineticsMotionIds.CUE_COMET, KineticsMotionIds.CUE_MOMENTUM_BANK, KineticsMotionIds.CUE_IMPACT,
      KineticsMotionIds.CUE_GLINT, KineticsMotionIds.CUE_CONDUCTOR_SURGE);

  /** The pair abilities' own cues, each a coded cue under {@code kinetics/}. */
  private static final List<String> PAIR_CUES = List.of(
      "air_catch", "anvil_sparks", "bone_blast", "braced_recoil", "bramble_grow", "bramble_wither", "brewed_burst",
      "burning_lance", "carried_fall", "charge_echo", "charge_rewind", "coil_unwind", "crater_smash", "debt_tick",
      "depth_charge", "depth_dive", "desperate_zone", "driven_in", "driven_shafts", "fire_transfer", "golem_anchor",
      "golem_charge", "golem_land", "golem_launch", "guard_stack", "hot_ripple", "hunting_mark", "kicked_dust",
      "lance_drain", "lance_rally", "long_arm", "lunge_bore", "lunge_shade", "makers_mark", "mapped_skate",
      "mount_surge", "pack_brace", "pack_land", "pack_launch", "phase_lunge", "pinned_stride", "quake_shell",
      "quiver_quake", "rune_shatter", "running_edge", "running_wound", "sandbag_brace", "scrap_smash", "seed_land",
      "seeding_smash", "seeding_sprout", "seismic_echo", "seismic_ping", "shadow_drop", "shield_comet",
      "shield_glance", "shrapnel", "small_fists", "spear_chisel", "splitting_smash", "stepping_hop", "stone_frame",
      "sunder_notch", "sweep_lunge", "thunder_smash", "timber_quake", "time_pin", "time_shatter", "tipped_spear",
      "titan_hurl", "wall_plant_smash", "wall_scuff", "wall_shove", "water_skim");

  public static final Binding MOON_JUMP = bind(KineticsMotionIds.BIND_MOON_JUMP, VanillaAction.JUMP, Gesture.PRESS,
      Id.adapt("kinetics/moon_jump"),
      Id.adapt("kinetics/upgrade/featherweight"));
  public static final Binding SKATE_BRAKE = bind(KineticsMotionIds.BIND_SKATE_BRAKE, VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("kinetics/surface_skate"));
  /** Mass Shift's form change, and Comet's in its place. */
  public static final Binding MASS_SHIFT = bind(Id.adapt("kinetics/mass_shift"), VanillaAction.SWAP_HANDS,
      Gesture.PRESS,
      Id.adapt("kinetics/mass_shift"),
      Id.adapt("kinetics/upgrade/comet"));
  /** Meteor Cadence's dive, and Comet's in its place. */
  public static final Binding METEOR_DIVE = bind(Id.adapt("kinetics/meteor_dive"), VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("kinetics/meteor_cadence"),
      Id.adapt("kinetics/upgrade/comet"),
      BindingOwners.pair("kinetics", "seaborne", AbilitySlot.FIRST));
  public static final Binding TERMINAL_TOGGLE = bind(Id.adapt("kinetics/terminal_toggle"), VanillaAction.SNEAK,
      Gesture.PRESS,
      Id.adapt("kinetics/terminal_toggle"));
  public static final Binding HEAVY_FRAME = bind(Id.adapt("kinetics/heavy_frame"), VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("kinetics/heavy_frame"),
      BindingOwners.pair("kinetics", "golemancy", AbilitySlot.SECOND),
      BindingOwners.pair("kinetics", "pickaxe", AbilitySlot.SECOND));
  public static final Binding STEPPING_HOP = bind(Id.adapt("kinetics/stepping_hop"), VanillaAction.SNEAK, Gesture.HOLD,
      BindingOwners.pair("kinetics", "architect", AbilitySlot.SECOND));
  public static final Binding RECOILED_CHARGE = bind(Id.adapt("kinetics/recoiled_charge"), VanillaAction.USE,
      Gesture.PRESS,
      BindingOwners.pair("kinetics", "chronos", AbilitySlot.THIRD));
  public static final Binding AIR_CATCH = bind(Id.adapt("kinetics/air_catch"), VanillaAction.ATTACK, Gesture.PRESS,
      BindingOwners.pair("kinetics", "unarmed", AbilitySlot.THIRD));

  private static final List<Binding> BINDINGS = List.of(MOON_JUMP, SKATE_BRAKE, MASS_SHIFT, METEOR_DIVE,
      TERMINAL_TOGGLE, HEAVY_FRAME, STEPPING_HOP, RECOILED_CHARGE, AIR_CATCH);

  private KineticsDeclarations() {
  }

  public static void declare(Declarations declarations) {
    for (Binding binding : BINDINGS) {
      declarations.binding(binding);
    }
    declarations.motion(KineticsMotionIds.KERNEL_MOON_HOP, KineticsKernels.moonHop(KineticsMotionIds.BIND_MOON_JUMP));
    declarations.motion(KineticsMotionIds.KERNEL_SKATE, KineticsKernels.skate(KineticsMotionIds.BIND_SKATE_BRAKE));
    declarations.motion(KineticsMotionIds.KERNEL_METEOR, KineticsKernels.meteor());
    declarations.motion(KineticsMotionIds.KERNEL_LUNGE, KineticsKernels.lunge());
    declarations.motion(KineticsMotionIds.KERNEL_CHARGE_REPORT, KineticsKernels.chargeReport());
    declarations.motion(KineticsMotionIds.KERNEL_MOUNT_LUNGE, KineticsKernels.mountLunge());
    for (Id cue : CUES) {
      declarations.cue(cue, CueSource.renderer());
    }
    for (String name : PAIR_CUES) {
      declarations.cue(Id.adapt("kinetics/" + name), CueSource.renderer());
    }
    declarations.effect(CustomEffect.builder(AdaptIds.Effects.PINNED, Id.minecraft("slowness"))
        .category(EffectCategory.HARMFUL).color(new Rgb(122, 96, 72)).build());
    declarations.sound(new SoundDefinition(KineticsMotionIds.SOUND_WIND_LOOP, Id.minecraft("item.elytra.flying")));
    declarations.sound(new SoundDefinition(KineticsMotionIds.SOUND_RUBBER_THUD,
      Id.minecraft("block.slime_block.fall")));
    declarations.sound(new SoundDefinition(KineticsMotionIds.SOUND_CHAIN_TENSION, Id.minecraft("block.chain.place")));
    declarations.sound(new SoundDefinition(KineticsMotionIds.SOUND_ANVIL_THUD, Id.minecraft("block.anvil.land")));
    declarations.palette(palette());
  }

  private static Binding bind(Id id, VanillaAction follows, Gesture gesture, Id... owners) {
    Binding.Builder builder = Binding.builder(id, follows).category(KineticsMotionIds.SKILL).gesture(gesture);
    for (Id owner : owners) {
      builder.owner(owner);
    }
    return builder.build();
  }


  /** The palette, the same table as {@code assets/adapt/adapt_fx/palette/kinetics.json}. */
  static SkillPalette palette() {
    return new SkillPalette(KineticsMotionIds.SKILL, List.of(
        swap("cloud", "dustwave"),
        swap("poof", "dustwave"),
        swap("block", "dustwave"),
        swap("crit", "impact_ring"),
        swap("explosion", "impact_ring"),
        swap("sweep_attack", "impact_ring"),
        swap("end_rod", "mass_mote"),
        swap("enchanted_hit", "spring")));
  }

  private static SkillPalette.Swap swap(String vanilla, String particle) {
    return new SkillPalette.Swap(Id.minecraft(vanilla), Id.adapt(particle), null);
  }
}
