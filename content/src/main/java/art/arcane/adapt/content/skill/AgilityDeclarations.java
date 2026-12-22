package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.agility.upgraded.GrapplingLine;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.motion.MotionKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** What Agility declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class AgilityDeclarations {
  private static final List<Id> CUES = List.of(
      AgilityMotionIds.CUE_WALL_LATCH, AgilityMotionIds.CUE_WALL_KICK, AgilityMotionIds.CUE_SUPER_JUMP_CHARGE,
      AgilityMotionIds.CUE_SKY_FOLD, AgilityMotionIds.CUE_SKY_BEAT,
      AgilityMotionIds.CUE_SUPER_JUMP, AgilityMotionIds.CUE_DASH, AgilityMotionIds.CUE_SLIDE,
      AgilityMotionIds.CUE_LADDER_SLIDE, AgilityMotionIds.CUE_VAULT, AgilityMotionIds.CUE_KIP_UP,
      AgilityMotionIds.CUE_ROLL, AgilityMotionIds.CUE_WIND_UP, AgilityMotionIds.CUE_DODGE,
      AgilityMotionIds.CUE_FOOTFALL, AgilityMotionIds.CUE_AIR_JUMP, AgilityMotionIds.CUE_GRAPPLE_FIRE,
      AgilityMotionIds.CUE_GRAPPLE_RELEASE, AgilityMotionIds.CUE_PLATES_SHED, AgilityMotionIds.CUE_FEARLESS_ROLL,
      AgilityMotionIds.CUE_WIND_IGNITE, AgilityMotionIds.CUE_WIND_DOWN, AgilityMotionIds.CUE_WIND_STRAPS);

  /** The pair abilities' own cues, each a coded cue under {@code agility/}. */
  private static final List<String> PAIR_CUES = List.of(
      "apex_volley", "hang_shot", "run_and_gun", "banked_stride", "bark_plates", "blast_off",
      "bloodline_drain", "blur_lost", "blur_trail", "bone_roll", "boot_print", "bore_dash", "bridge_fade",
      "bridge_slab", "carried_venom", "crows_nest", "earthswim", "echo_dash", "ember_wake",
      "felling_blow", "flying_kick", "homing_comet", "hopscotch", "forged_line", "gathered_release", "gathered_runes", "hamstring", "hamstring_limp", "hellbounce",
      "ink_kick", "iron_exchange", "iron_stampede", "kicked_dirt", "kicked_dirt_burst",
      "kite_shield", "leap_frog", "light_plating", "lookout_leap", "low_slash", "phase_dash", "ice_axe",
      "next_quarry", "rally_charge", "rally_slam", "reach_arc", "return_fire", "return_rift", "rift_line",
      "run_it_down", "rune_glide", "rune_glide_fade", "running_dose", "running_guard", "rolling_loam", "running_pack", "saddle_drop",
      "shadow_dash", "sideways_smash",
      "harpoon_leap", "water_runner", "slide_tackle", "sliding_tackle",
      "spare_plates", "splitting_dash", "springback_riposte", "springback_rise", "snapback", "studied_dodge", "surveyors_run",
      "tailored_stride", "time_wake", "tuck_and_vanish", "tunnel_runner", "wall_kick_off", "wall_spring_cut", "warded_reflexes",
      "waymark_run", "grazing_stride", "bramble_dash", "swarm_wake");

  private AgilityDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.item(GrapplingLine.ITEM);
    bindings(declarations);
    declarations.motion(AgilityMotionIds.KERNEL_WALL_JUMP, AgilityKernels.wallJump(AgilityMotionIds.BIND_WALL_JUMP));
    declarations.motion(AgilityMotionIds.KERNEL_AIR_DASH, AgilityKernels.airDash(AgilityMotionIds.BIND_AIR_DASH));
    declarations.motion(AgilityMotionIds.KERNEL_SLIDE, AgilityKernels.slide(AgilityMotionIds.BIND_SLIDE));
    declarations.motion(AgilityMotionIds.KERNEL_LADDER_SLIDE, AgilityKernels.ladderSlide());
    declarations.motion(AgilityMotionIds.KERNEL_VAULT, AgilityKernels.vault());
    declarations.motion(AgilityMotionIds.KERNEL_KIP_UP, AgilityKernels.kipUp());
    declarations.motion(AgilityMotionIds.KERNEL_ROLL, AgilityKernels.roll(AgilityMotionIds.BIND_ROLL));
    declarations.motion(AgilityMotionIds.KERNEL_SIDESTEP, AgilityKernels.sidestep());
    declarations.motion(AgilityMotionIds.KERNEL_SKYRUNNER, AgilityKernels.skyrunner(AgilityMotionIds.BIND_WALL_JUMP,
        AgilityMotionIds.BIND_AIR_DASH));
    declarations.motion(AgilityMotionIds.KERNEL_GRAPPLE, AgilityKernels.grapple());
    declarations.motion(AgilityMotionIds.KERNEL_PUSH, AgilityKernels.push());
    declarations.motion(AgilityMotionIds.KERNEL_MOUNT_LEAP, AgilityKernels.mountLeap());
    declarations.motion(AgilityMotionIds.KERNEL_HANG, AgilityKernels.hang());
    declarations.motion(AgilityMotionIds.KERNEL_RUNE_GLIDE, AgilityKernels.runeGlide());
    declarations.motion(AgilityMotionIds.KERNEL_WATER_RUN, AgilityKernels.waterRun());
    declarations.motion(AgilityMotionIds.KERNEL_BRIDGE, AgilityKernels.bridge());
    declarations.motion(AgilityMotionIds.KERNEL_USE_SPEED, MotionKernels.USE_STRIDE);
    for (Id cue : CUES) {
      declarations.cue(cue, CueSource.renderer());
    }
    for (String name : PAIR_CUES) {
      declarations.cue(Id.adapt("agility/" + name), CueSource.renderer());
    }
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.AGILITY_WALL_KICK,
        Id.minecraft("item.armor.equip_leather")));
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.AGILITY_WALL_SCRAPE, Id.minecraft("block.ladder.step")));
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.AGILITY_ROLL, Id.minecraft("block.wool.fall")));
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.AGILITY_PHASE_THROUGH,
        Id.minecraft("entity.enderman.teleport")));
    declarations.sound(new SoundDefinition(AgilityMotionIds.SOUND_HOOK_FIRE,
      Id.minecraft("entity.fishing_bobber.throw")));
    declarations.sound(new SoundDefinition(AgilityMotionIds.SOUND_HOOK_REEL,
        Id.minecraft("entity.fishing_bobber.retrieve")));
    declarations.sound(new SoundDefinition(AgilityMotionIds.SOUND_SLIDE, Id.minecraft("block.gravel.step")));
    declarations.palette(palette());
  }

  public static final Binding WALL_JUMP = bind(AgilityMotionIds.BIND_WALL_JUMP, VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("agility/wall_jump"),
      Id.adapt("agility/upgrade/skyrunner"),
      BindingOwners.pair("agility", "axes", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "crafting", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "enchanting", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "pickaxe", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "ranged", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "swords", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "unarmed", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "unarmed", AbilitySlot.SECOND));
  public static final Binding SUPER_JUMP = bind(AgilityMotionIds.BIND_SUPER_JUMP, VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("agility/super_jump"),
      Id.adapt("agility/upgrade/skyrunner"),
      BindingOwners.pair("agility", "axes", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "brewing", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "discovery", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "nether", AbilitySlot.THIRD));
  public static final Binding AIR_DASH = bind(AgilityMotionIds.BIND_AIR_DASH, VanillaAction.ATTACK, Gesture.PRESS,
      Id.adapt("agility/air_dash"),
      Id.adapt("agility/upgrade/skyrunner"),
      BindingOwners.pair("agility", "architect", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "axes", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "axes", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "brewing", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "chronos", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "chronos", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "crafting", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "enchanting", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "golemancy", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "herbalism", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "hunter", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "kinetics", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "kinetics", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "pickaxe", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "rift", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "seaborne", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "seaborne", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "stealth", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "tragoul", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "unarmed", AbilitySlot.FIRST));
  public static final Binding SLIDE = bind(AgilityMotionIds.BIND_SLIDE, VanillaAction.SNEAK, Gesture.PRESS,
      Id.adapt("agility/slipstream_slide"),
      Id.adapt("agility/upgrade/slipstream"),
      BindingOwners.pair("agility", "blocking", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "brewing", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "brewing", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "enchanting", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "excavation", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "excavation", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "herbalism", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "hunter", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "seaborne", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "seaborne", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "swords", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "tragoul", AbilitySlot.SECOND),
      BindingOwners.pair("kinetics", "agility", AbilitySlot.THIRD));
  public static final Binding ROLL = bind(AgilityMotionIds.BIND_ROLL, VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("agility/roll_landing"),
      Id.adapt("agility/upgrade/untouchable"),
      BindingOwners.pair("agility", "stealth", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "tragoul", AbilitySlot.THIRD),
      BindingOwners.pair("kinetics", "agility", AbilitySlot.FIRST));

  /** Every binding Agility's own adaptations declare. */
  public static final List<Binding> BINDINGS = List.of(WALL_JUMP, SUPER_JUMP, AIR_DASH, SLIDE, ROLL);

  private static void bindings(Declarations declarations) {
    for (Binding binding : BINDINGS) {
      declarations.binding(binding);
    }
  }

  private static Binding bind(Id id, VanillaAction follows, Gesture gesture, Id... owners) {
    Binding.Builder builder = Binding.builder(id, follows).category(AgilityMotionIds.SKILL).gesture(gesture);
    for (Id owner : owners) {
      builder.owner(owner);
    }
    return builder.build();
  }


  /** The palette, the same table as {@code assets/adapt/adapt_fx/palette/agility.json}. */
  static SkillPalette palette() {
    return new SkillPalette(AgilityMotionIds.SKILL, List.of(
        swap("cloud", "gust"),
        swap("poof", "gust"),
        swap("block", "scuff"),
        swap("crit", "speedline"),
        swap("sweep_attack", "speedline"),
        swap("end_rod", "afterimage")));
  }

  private static SkillPalette.Swap swap(String vanilla, String particle) {
    return new SkillPalette.Swap(Id.minecraft(vanilla), Id.adapt(particle), null);
  }
}
