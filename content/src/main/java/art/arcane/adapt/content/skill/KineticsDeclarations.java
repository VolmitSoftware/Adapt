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
import art.arcane.adapt.content.motion.MotionKernels;
import art.arcane.adapt.content.mutation.pairs.kinetics.WallRun;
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
      KineticsMotionIds.CUE_COMET, KineticsMotionIds.CUE_IMPACT,
      KineticsMotionIds.CUE_GLINT, KineticsMotionIds.CUE_RIPOSTE, KineticsMotionIds.CUE_CONDUCTOR_SURGE,
      KineticsMotionIds.CUE_FRAME_SHOVE, KineticsMotionIds.CUE_PIKEMAN_SHOVE, KineticsMotionIds.CUE_SHRED);

  /** The pair abilities' own cues, each a coded cue under {@code kinetics/}. */
  private static final List<String> PAIR_CUES = List.of(
      "aftershock", "air_catch", "blast_rider", "soulfire_brand", "withering_crater", "anvil_drop", "anvil_sparks", "battle_brew", "borrowed_weight", "bone_blast", "bramble_crater", "breakfall_quake", "brought_to_bay",
      "blink_smash", "brewed_burst", "charge_echo", "charge_rewind", "cleaving_lance",
      "depth_charge", "depth_dive", "tether_shot",
      "bulwark_call", "golem_charge", "golem_land", "golem_launch", "hearty_blow",
      "hew_and_hammer", "hurled_maul",
      "lance_drain", "lance_rally", "landing_guard", "long_haul", "drill_lance", "lunge_shade",
      "mount_surge", "overbuilt_charge", "pack_brace", "pack_land", "pack_launch", "palisade", "phalanx_jab", "phase_lunge", "pillar_launch", "pinned_stride", "pounce",
      "running_wound_cut", "sky_juggle", "smash_volley", "scrap_smash",
      "shadow_drop", "shattered_flask", "fault_line", "mole_strike", "earthen_mantle",
      "shielded_charge", "shrapnel", "skewer_slide", "small_fists", "sounding_slam", "shed_stone", "staked_snare", "struck_rock", "stopped_impact", "stopped_impact_thaw", "studied_strike",
      "spell_splash", "threshing_wind", "thunder_smash", "torn_folio",
      "titan_hurl", "void_shove", "wall_run", "water_skim");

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

  private static final List<Binding> BINDINGS = List.of(MASS_SHIFT, METEOR_DIVE, TERMINAL_TOGGLE);

  private KineticsDeclarations() {
  }

  public static void declare(Declarations declarations) {
    for (Binding binding : BINDINGS) {
      declarations.binding(binding);
    }
    declarations.motion(KineticsMotionIds.KERNEL_MOON_HOP, KineticsKernels.moonHop());
    declarations.motion(KineticsMotionIds.KERNEL_SKATE, KineticsKernels.skate());
    declarations.motion(KineticsMotionIds.KERNEL_METEOR, KineticsKernels.meteor());
    declarations.motion(KineticsMotionIds.KERNEL_LUNGE, KineticsKernels.lunge());
    declarations.motion(KineticsMotionIds.KERNEL_CHARGE_REPORT, KineticsKernels.chargeReport());
    declarations.motion(KineticsMotionIds.KERNEL_MOUNT_LUNGE, KineticsKernels.mountLunge());
    declarations.motion(WallRun.KERNEL, MotionKernels.WALL_RUN);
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
