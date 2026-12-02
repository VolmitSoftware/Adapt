package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.agility.upgraded.GrapplingLine;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.data.DataCodec;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** What Agility declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class AgilityDeclarations {
  private static final List<Id> CUES = List.of(
      AgilityMotionIds.CUE_WALL_LATCH, AgilityMotionIds.CUE_WALL_KICK, AgilityMotionIds.CUE_SUPER_JUMP_CHARGE,
      AgilityMotionIds.CUE_SUPER_JUMP, AgilityMotionIds.CUE_DASH, AgilityMotionIds.CUE_SLIDE,
      AgilityMotionIds.CUE_LADDER_SLIDE, AgilityMotionIds.CUE_VAULT, AgilityMotionIds.CUE_KIP_UP,
      AgilityMotionIds.CUE_ROLL, AgilityMotionIds.CUE_WIND_UP, AgilityMotionIds.CUE_DODGE,
      AgilityMotionIds.CUE_FOOTFALL, AgilityMotionIds.CUE_AIR_JUMP, AgilityMotionIds.CUE_GRAPPLE_FIRE,
      AgilityMotionIds.CUE_GRAPPLE_RELEASE, AgilityMotionIds.CUE_PLATES_SHED, AgilityMotionIds.CUE_FEARLESS_ROLL,
      AgilityMotionIds.CUE_WIND_IGNITE, AgilityMotionIds.CUE_WIND_DOWN);

  /** The pair abilities' own cues, each a coded cue under {@code agility/}. */
  private static final List<String> PAIR_CUES = List.of(
      "arrow_piton", "bark_plates", "bearing_dash", "blast_rider", "blast_rider_land", "blink_reflex",
      "bloodline_drain", "blur_lost", "bone_roll", "boot_print", "bottle_dodge", "breaching_dash", "bridge_fade",
      "bridge_slab", "cloud_wake", "dive_roll", "dune_plume", "echo_dash", "ember_rescue", "ember_wake", "fall_back",
      "fall_back_brace", "familiar_volley", "flying_kick", "gap_vault", "golem_catch", "hamstring", "harvest_sprout",
      "harvest_sweep", "haystack_roll", "ink_kick", "iron_springboard", "kicked_dirt", "kicked_dirt_burst",
      "kite_shield", "leap_frog", "light_plating", "low_slash", "phase_dash", "pick_bite", "pick_groove",
      "pocket_handhold", "quarry_land", "quarry_legs", "quarry_mark", "reach_arc", "return_fire", "rising_hew",
      "run_it_down", "rune_etch", "runners_ration", "running_dose", "running_pack", "saddle_drop", "sand_swim",
      "scaffold_top", "shadow_dash", "shed_plating", "shield_deflect", "shield_roll", "sideways_smash",
      "skipping_stone", "slick_slide", "slide_tackle", "sliding_draw", "sliding_tackle", "slipstream_pocket",
      "splitting_dash", "springback_riposte", "springback_rise", "stasis_clock", "stone_stride", "studied_roll",
      "tailored_stride", "tuck_and_vanish", "wall_kick_off", "wall_spring_cut", "wall_stasis", "warded_reflexes",
      "waterfall_latch", "well_fed_stride");

  /** Road charge stored on enchanted boots by Roadworn Runes: blocks run and blocks needed, in tenths. */
  public record RoadCharge(double blocks, double full) {
  }

  private static final int ROAD_BAR_CELLS = 10;
  public static final DataCodec<RoadCharge> ROAD_CHARGE_CODEC = DataCodecs.map(DataCodecs.INT_ARRAY,
      (RoadCharge charge) -> new int[] {(int) Math.round(charge.blocks() * 10D), (int) Math.round(charge.full() * 10D)},
      (int[] stored) -> stored.length < 2 ? null : new RoadCharge(stored[0] / 10D, stored[1] / 10D));
  public static final ItemComponent.Definition<RoadCharge> ROAD_CHARGE = ItemComponent.of(Id.adapt("agility/road_charge"),
      ROAD_CHARGE_CODEC, AgilityDeclarations::roadBar);

  private AgilityDeclarations() {
  }

  /** A rune bar filled by the share of the charge run so far, with the blocks run and needed. */
  static List<String> roadBar(RoadCharge charge) {
    double share = charge.full() <= 0D ? 0D : Math.max(0D, Math.min(1D, charge.blocks() / charge.full()));
    int filled = (int) Math.floor(share * ROAD_BAR_CELLS);
    return List.of("<dark_aqua>\u16B1 </dark_aqua><aqua>" + "\u25AE".repeat(filled) + "</aqua><dark_gray>"
        + "\u25AE".repeat(ROAD_BAR_CELLS - filled) + "</dark_gray> <gray>" + (int) Math.floor(charge.blocks()) + "/"
        + (int) Math.ceil(charge.full()) + "</gray>");
  }

  public static void declare(Declarations declarations) {
    declarations.item(GrapplingLine.ITEM);
    bindings(declarations);
    declarations.motion(AgilityMotionIds.KERNEL_WALL_JUMP, AgilityKernels.wallJump(AgilityMotionIds.BIND_WALL_JUMP));
    declarations.motion(AgilityMotionIds.KERNEL_AIR_DASH, AgilityKernels.airDash(AgilityMotionIds.BIND_AIR_DASH));
    declarations.motion(AgilityMotionIds.KERNEL_SLIDE, AgilityKernels.slide(AgilityMotionIds.BIND_SLIDE));
    declarations.motion(AgilityMotionIds.KERNEL_LADDER_SLIDE, AgilityKernels.ladderSlide());
    declarations.motion(AgilityMotionIds.KERNEL_VAULT, AgilityKernels.vault(AgilityMotionIds.BIND_VAULT));
    declarations.motion(AgilityMotionIds.KERNEL_KIP_UP, AgilityKernels.kipUp(AgilityMotionIds.BIND_KIP_UP));
    declarations.motion(AgilityMotionIds.KERNEL_ROLL, AgilityKernels.roll(AgilityMotionIds.BIND_ROLL));
    declarations.motion(AgilityMotionIds.KERNEL_SIDESTEP, AgilityKernels.sidestep());
    declarations.motion(AgilityMotionIds.KERNEL_SKYRUNNER, AgilityKernels.skyrunner(AgilityMotionIds.BIND_WALL_JUMP,
        AgilityMotionIds.BIND_AIR_JUMP, AgilityMotionIds.BIND_AIR_DASH));
    declarations.motion(AgilityMotionIds.KERNEL_GRAPPLE, AgilityKernels.grapple(AgilityMotionIds.BIND_GRAPPLE));
    declarations.motion(AgilityMotionIds.KERNEL_PUSH, AgilityKernels.push());
    declarations.motion(AgilityMotionIds.KERNEL_MOUNT_LEAP, AgilityKernels.mountLeap());
    for (Id cue : CUES) {
      declarations.cue(cue, CueSource.renderer());
    }
    for (String name : PAIR_CUES) {
      declarations.cue(Id.adapt("agility/" + name), CueSource.renderer());
    }
    declarations.component(ROAD_CHARGE);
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
    declarations.sound(new SoundDefinition(AgilityMotionIds.SOUND_VAULT, Id.minecraft("entity.phantom.flap")));
    declarations.sound(new SoundDefinition(AgilityMotionIds.SOUND_SLIDE, Id.minecraft("block.gravel.step")));
    declarations.palette(palette());
  }

  public static final Binding WALL_JUMP = bind(AgilityMotionIds.BIND_WALL_JUMP, VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("agility/wall_jump"),
      Id.adapt("agility/upgrade/skyrunner"),
      BindingOwners.pair("agility", "ranged", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "architect", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "seaborne", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "pickaxe", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "chronos", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "unarmed", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "golemancy", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "swords", AbilitySlot.FIRST),
      BindingOwners.pair("kinetics", "agility", AbilitySlot.SECOND));
  public static final Binding SUPER_JUMP = bind(AgilityMotionIds.BIND_SUPER_JUMP, VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("agility/super_jump"),
      Id.adapt("agility/upgrade/skyrunner"));
  public static final Binding AIR_DASH = bind(AgilityMotionIds.BIND_AIR_DASH, VanillaAction.ATTACK, Gesture.PRESS,
      Id.adapt("agility/air_dash"),
      Id.adapt("agility/upgrade/skyrunner"),
      BindingOwners.pair("agility", "discovery", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "tragoul", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "pickaxe", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "chronos", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "nether", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "unarmed", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "rift", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "hunter", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "stealth", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "kinetics", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "axes", AbilitySlot.FIRST));
  public static final Binding SLIDE = bind(AgilityMotionIds.BIND_SLIDE, VanillaAction.SNEAK, Gesture.PRESS,
      Id.adapt("agility/slipstream_slide"),
      Id.adapt("agility/upgrade/slipstream"),
      BindingOwners.pair("agility", "nether", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "tragoul", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "swords", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "excavation", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "seaborne", AbilitySlot.FIRST),
      BindingOwners.pair("agility", "kinetics", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "blocking", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "ranged", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "hunter", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "rift", AbilitySlot.SECOND));
  public static final Binding VAULT = bind(AgilityMotionIds.BIND_VAULT, VanillaAction.JUMP, Gesture.PRESS,
      Id.adapt("agility/vault"));
  public static final Binding KIP_UP = bind(AgilityMotionIds.BIND_KIP_UP, VanillaAction.JUMP, Gesture.PRESS,
      Id.adapt("agility/kip_up"),
      Id.adapt("agility/upgrade/untouchable"),
      BindingOwners.pair("agility", "golemancy", AbilitySlot.SECOND),
      BindingOwners.pair("agility", "seaborne", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "excavation", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "axes", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "crafting", AbilitySlot.THIRD),
      BindingOwners.pair("agility", "swords", AbilitySlot.THIRD));
  public static final Binding ROLL = bind(AgilityMotionIds.BIND_ROLL, VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("agility/roll_landing"),
      Id.adapt("agility/upgrade/untouchable"),
      BindingOwners.pair("agility", "tragoul", AbilitySlot.THIRD));
  public static final Binding AIR_JUMP = bind(AgilityMotionIds.BIND_AIR_JUMP, VanillaAction.JUMP, Gesture.PRESS,
      Id.adapt("agility/upgrade/skyrunner"));
  public static final Binding GRAPPLE = bind(AgilityMotionIds.BIND_GRAPPLE, VanillaAction.USE, Gesture.HOLD,
      Id.adapt("agility/upgrade/skyrunner"));

  /** Every binding Agility's own adaptations declare. */
  public static final List<Binding> BINDINGS = List.of(WALL_JUMP, SUPER_JUMP, AIR_DASH, SLIDE, VAULT, KIP_UP, ROLL,
      AIR_JUMP, GRAPPLE);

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
