package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.content.item.BoundRedstoneTorch;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** What Architect declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class ArchitectDeclarations {
  public static final Id SKILL = Id.adapt("architect");

  /** Values of the {@code phase} state of the foundation family. */
  public static final int FORMING = 0;
  public static final int SOLID = 1;
  public static final int FLICKERING = 2;
  public static final int FADING = 3;
  public static final String PHASE = "phase";

  /** Values of the {@code variant} state of {@code adapt:foundation}. */
  public static final int PLAIN = 0;
  public static final int RUNE = 1;
  public static final int MARROW = 2;
  public static final int BOUNCE = 3;
  public static final String VARIANT = "variant";

  public static final CustomBlock.Definition<CustomBlock.Plain> FOUNDATION =
      foundationFamily(AdaptIds.Blocks.FOUNDATION, Id.minecraft("tinted_glass")).state(VARIANT, 4).build();
  public static final CustomBlock.Definition<CustomBlock.Plain> ELEVATOR =
      CustomBlock.builder(AdaptIds.Blocks.ELEVATOR, Id.minecraft("note_block")).state("lit", 2).build();

  public static final Id CHALK_DUST = Id.adapt("architect/chalk_dust");
  public static final Id BLUEPRINT = Id.adapt("architect/blueprint");
  public static final Id MORTAR = Id.adapt("architect/mortar");

  public static final Id FOUNDATION_PLACE = Id.adapt("architect.foundation_place");
  public static final Id ELEVATOR_HUM = Id.adapt("architect.elevator_hum");

  public static final Id ELEVATOR_RIDE = Id.adapt("architect/elevator_ride");
  public static final Id BOUNCE_PAD = Id.adapt("architect/bounce_pad");

  public static final Binding BIND_PLACEMENT = bind(Id.adapt("architect/placement"), VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("architect/placement"), BindingOwners.pair("architect", "hunter", AbilitySlot.SECOND), BindingOwners.pair("architect", "pickaxe", AbilitySlot.FIRST),
      BindingOwners.pair("architect", "chronos", AbilitySlot.THIRD), BindingOwners.pair("architect", "herbalism", AbilitySlot.FIRST),
      BindingOwners.pair("architect", "rift", AbilitySlot.SECOND), BindingOwners.pair("architect", "seaborne", AbilitySlot.FIRST),
      BindingOwners.pair("brewing", "architect", AbilitySlot.THIRD));
  public static final Binding BIND_SCAFFOLD = bind(Id.adapt("architect/scaffold"), VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("architect/scaffolder"), BindingOwners.pair("architect", "hunter", AbilitySlot.FIRST), BindingOwners.pair("architect", "seaborne", AbilitySlot.SECOND));
  public static final Binding BIND_SNEAK_PLACE = bind(Id.adapt("architect/sneak_place"), VanillaAction.SNEAK,
      Gesture.HOLD, BindingOwners.pair("architect", "brewing", AbilitySlot.FIRST), BindingOwners.pair("architect", "swords", AbilitySlot.SECOND),
      BindingOwners.pair("architect", "stealth", AbilitySlot.FIRST));
  public static final Binding BIND_ROTATE = bind(Id.adapt("architect/rotate"), VanillaAction.ATTACK, Gesture.PRESS,
      Id.adapt("architect/smart_shape"));
  public static final Binding BIND_STONECUTTER = bind(Id.adapt("architect/stonecutter"), VanillaAction.ATTACK,
      Gesture.PRESS, Id.adapt("architect/stonecutter_savant"));
  public static final Binding BIND_REMOTE_LINK = bind(Id.adapt("architect/remote_link"), VanillaAction.SNEAK,
      Gesture.HOLD, Id.adapt("architect/wireless_redstone"));
  public static final Binding BIND_CHALK_CLEAR = bind(Id.adapt("architect/chalk_clear"), VanillaAction.SNEAK,
      Gesture.HOLD, Id.adapt("architect/chalk_line"));
  public static final Binding BIND_CHALK_MODE = bind(Id.adapt("architect/chalk_mode"), VanillaAction.SWAP_HANDS,
      Gesture.PRESS, Id.adapt("architect/chalk_line"));
  public static final Binding BIND_CHALK_FILL = bind(Id.adapt("architect/chalk_fill"), VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("architect/upgrade/master_builder"), BindingOwners.pair("architect", "crafting", AbilitySlot.FIRST));
  public static final Binding BIND_WRECKING = bind(Id.adapt("architect/wrecking"), VanillaAction.SNEAK, Gesture.HOLD,
      Id.adapt("architect/upgrade/wrecking_hand"));
  public static final Binding BIND_TEMPLATE_ALT = bind(Id.adapt("architect/template_alt"), VanillaAction.SNEAK,
      Gesture.HOLD, Id.adapt("architect/upgrade/skyhook"), BindingOwners.pair("architect", "crafting", AbilitySlot.FIRST));
  public static final Binding BIND_TEMPLATE_MODE = bind(Id.adapt("architect/template_mode"), VanillaAction.SWAP_HANDS,
      Gesture.PRESS, Id.adapt("architect/upgrade/skyhook"));
  public static final Binding BIND_ERASER = bind(Id.adapt("architect/eraser"), VanillaAction.SNEAK, Gesture.HOLD,
      BindingOwners.pair("architect", "unarmed", AbilitySlot.FIRST), BindingOwners.pair("architect", "unarmed", AbilitySlot.THIRD));
  public static final Binding BIND_BREAKDOWN = bind(Id.adapt("architect/breakdown"), VanillaAction.SNEAK, Gesture.HOLD,
      BindingOwners.pair("architect", "crafting", AbilitySlot.SECOND));

  /** Every binding the skill declares, in declaration order. */
  public static final List<Binding> BINDINGS = List.of(BIND_PLACEMENT, BIND_SCAFFOLD, BIND_SNEAK_PLACE, BIND_ROTATE,
      BIND_STONECUTTER, BIND_REMOTE_LINK, BIND_CHALK_CLEAR, BIND_CHALK_MODE, BIND_CHALK_FILL, BIND_WRECKING, BIND_TEMPLATE_ALT,
      BIND_TEMPLATE_MODE, BIND_ERASER, BIND_BREAKDOWN);

  /** The skill's named cues. */
  public static final class Cues {
    public static final Id FOUNDATION_FORM = cue("foundation_form");
    public static final Id SIGNAL_ARC = cue("signal_arc");
    public static final Id LIFT = cue("lift");
    public static final Id ROTATE = cue("rotate");
    public static final Id SCAFFOLD_DISSOLVE = cue("scaffold_dissolve");
    public static final Id STEADY_CHALK = cue("steady_chalk");
    public static final Id FILL_WAVE = cue("fill_wave");
    public static final Id UNDO = cue("undo");
    public static final Id SLAB_RIPPLE = cue("slab_ripple");
    public static final Id STRAP_FADE = cue("strap_fade");
    public static final Id BUBBLE_POCKET = cue("bubble_pocket");
    public static final Id COMBO_POP = cue("combo_pop");
    public static final Id BUILD_MEMORY = cue("build_memory");
    public static final Id ECHO_MASON = cue("echo_mason");
    public static final Id HELD_MOMENT = cue("held_moment");
    public static final Id DRAIN = cue("drain");
    public static final Id FREE_CLIMB = cue("free_climb");
    public static final Id STONE_CHIP = cue("stone_chip");
    public static final Id CYCLONE_ARC = cue("cyclone_arc");
    public static final Id BAR_RING = cue("bar_ring");
    public static final Id BASALT_CRUST = cue("basalt_crust");
    public static final Id EMBER_TRAIL = cue("ember_trail");
    public static final Id MARROW_KNIT = cue("marrow_knit");
    public static final Id SHAPE_TWEEN = cue("shape_tween");
    public static final Id SPEED_STREAK = cue("speed_streak");
    public static final Id BRAMBLE = cue("bramble");
    public static final Id TINCTURE_STAIN = cue("tincture_stain");
    public static final Id WARD_OVERLAY = cue("ward_overlay");
    public static final Id SOUND_RING = cue("sound_ring");
    public static final Id SIGHT_CUT = cue("sight_cut");
    public static final Id CUTTING_ON_THE_FLY = cue("cutting_on_the_fly");
    public static final Id FELLING_LINE = cue("felling_line");
    public static final Id STAKE_RING = cue("stake_ring");
    public static final Id CLEARCUT = cue("clearcut");
    public static final Id BELL_JAR = cue("bell_jar");
    public static final Id DISTILLERY_ROW = cue("distillery_row");
    public static final Id BUBBLE_SHAFT = cue("bubble_shaft");
    public static final Id KILN_GLOW = cue("kiln_glow");
    public static final Id CRUMBLE = cue("crumble");
    public static final Id KNUCKLE_POP = cue("knuckle_pop");
    public static final Id LIFT_ARRIVE = cue("lift_arrive");
    public static final Id SCAFFOLD_SET = cue("scaffold_set");
    public static final Id REFUND_GLINT = cue("refund_glint");
    public static final Id CUT_AND_FILL = cue("cut_and_fill");
    public static final Id FACE_CARVE = cue("face_carve");
    public static final Id STONEBOUND = cue("stonebound");
    public static final Id JOURNEYMAN_GOLEM = cue("journeyman_golem");
    public static final Id MASONRY_PLATING = cue("masonry_plating");
    public static final Id GLASS_LIFT = cue("glass_lift");
    public static final Id DEMOLISH_POP = cue("demolish_pop");
    public static final Id SLIDE_WALL = cue("slide_wall");
    public static final Id WALL_SLAM = cue("wall_slam");
    public static final Id SUPPLY_FLICK = cue("supply_flick");
    public static final Id SAVANT_BLADE = cue("savant_blade");
    public static final Id PLACEMENT_LAND = cue("placement_land");
    public static final Id SIGNAL_BIND = cue("signal_bind");
    public static final Id REMOTE_SPARK = cue("remote_spark");
    public static final Id FOUNDATION_FADE = cue("foundation_fade");
    public static final Id FOUNDATION_SPENT = cue("foundation_spent");
    public static final Id FOUNDATION_READY = cue("foundation_ready");
    public static final Id KENNEL_REST = cue("kennel_rest");
    public static final Id SPOIL_LINE = cue("spoil_line");
    public static final Id BERM_WAVE = cue("berm_wave");
    public static final Id THORN_PRICK = cue("thorn_prick");
    public static final Id HEADWALL = cue("headwall");
    public static final Id TROPHY_HALL = cue("trophy_hall");
    public static final Id MARKING_STONE = cue("marking_stone");
    public static final Id MORTAR_PUFF = cue("mortar_puff");
    public static final Id BRICK_EMBERS = cue("brick_embers");
    public static final Id SKIRMISH_TRAIL = cue("skirmish_trail");
    public static final Id SKIRMISH_REFUND = cue("skirmish_refund");
    public static final Id BRICK_LAUNCH = cue("brick_launch");
    public static final Id BRICK_IMPACT = cue("brick_impact");
    public static final Id DEMOLISH_TAG = cue("demolish_tag");
    public static final Id LIFT_DEPART = cue("lift_depart");
    public static final Id SCAFFOLD_WARN = cue("scaffold_warn");
    public static final Id SCAFFOLD_DENIED = cue("scaffold_denied");
    public static final Id REMOTE_FIZZLE = cue("remote_fizzle");
    public static final Id HOD_CALL = cue("hod_call");
    public static final Id SALVAGE_RIGHTS = cue("salvage_rights");
    public static final Id FIELD_SKETCHES = cue("field_sketches");
    public static final Id VILLAGE_FOUNDER = cue("village_founder");
    public static final Id HIGH_BUILD = cue("high_build");
    public static final Id TINCTURE_SET = cue("tincture_set");
    public static final Id BRACE_SET = cue("brace_set");
    public static final Id WARD_SET = cue("ward_set");
    public static final Id ELEVATOR_TEAR = cue("elevator_tear");
    public static final Id POCKET_TOPUP = cue("pocket_topup");
    public static final Id RIFT_PLACE = cue("rift_place");
    public static final Id PLANTED_RAMPART = cue("planted_rampart");
    public static final Id BASTION_STEP = cue("bastion_step");
    public static final Id COUNTER_VOLLEY = cue("counter_volley");
    public static final Id SCAFFOLD_POCKET = cue("scaffold_pocket");
    public static final Id BREAKDOWN_CHARGE = cue("breakdown_charge");
    public static final Id WORKSHOP_WALLS = cue("workshop_walls");
    public static final Id GRAND_LIBRARY = cue("grand_library");
    public static final Id ENCHANTED_PAVING = cue("enchanted_paving");
    public static final Id INSCRIBED_HALLS = cue("inscribed_halls");
    public static final Id FIELD_PLAN = cue("field_plan");
    public static final Id GREENHOUSE = cue("greenhouse");

    private Cues() {
    }

    private static Id cue(String name) {
      return Id.adapt("architect/" + name);
    }
  }

  private ArchitectDeclarations() {
  }

  /**
   * The temporary energy block family: no item or drops, immovable, blast-proof, unbreakable by anyone but its owner,
   * removed by its own tick, lit, with the four {@code phase} values forming, solid, flickering and fading.
   */
  public static CustomBlock.Builder<CustomBlock.Plain> foundationFamily(Id id, Id fallback) {
    return CustomBlock.builder(id, fallback).temporary().unbreakableByOthers().light(7).state(PHASE, 4);
  }

  /** Whether declared blocks are real game content where this runs. */
  public static boolean registered() {
    return Declarations.registered();
  }

  public static void declare(Declarations declarations) {
    declarations.item(MasonsTemplate.ITEM);
    for (CustomItem.Definition<CustomItem.Plain> chalk : ChalkWandItem.items()) {
      declarations.item(chalk);
    }
    declarations.item(BoundRedstoneTorch.ITEM);
    declarations.block(FOUNDATION);
    declarations.block(ELEVATOR);
    declarations.sound(new SoundDefinition(FOUNDATION_PLACE, Id.minecraft("block.deepslate.place")));
    declarations.sound(new SoundDefinition(ELEVATOR_HUM, Id.minecraft("block.beacon.ambient")));
    declarations.particle(new ParticleDefinition(CHALK_DUST, "architect_chalk_dust", ParticleDefinition.Motion.DRIFT, 20, 0.1F,
        0.16F, ParticleDefinition.Tint.CALLER, false, ParticleSpec.of(Id.minecraft("white_ash"))));
    declarations.particle(new ParticleDefinition(BLUEPRINT, "architect_blueprint", ParticleDefinition.Motion.GLINT, 14, 0.14F,
        0.1F, ParticleDefinition.Tint.SKILL, true, ParticleSpec.of(Id.minecraft("end_rod"))));
    declarations.particle(new ParticleDefinition(MORTAR, "architect_mortar", ParticleDefinition.Motion.FALL, 16, 0.12F, 0.12F,
        ParticleDefinition.Tint.BLOCK, false, ParticleSpec.of(Id.minecraft("ash"))));
    declarations.palette(new SkillPalette(SKILL, List.of(
        new SkillPalette.Swap(Id.minecraft("white_ash"), CHALK_DUST, null),
        new SkillPalette.Swap(Id.minecraft("cloud"), CHALK_DUST, Rgb.of(0xE8E4DA)),
        new SkillPalette.Swap(Id.minecraft("end_rod"), BLUEPRINT, null),
        new SkillPalette.Swap(Id.minecraft("electric_spark"), BLUEPRINT, null),
        new SkillPalette.Swap(Id.minecraft("ash"), MORTAR, null),
        new SkillPalette.Swap(Id.minecraft("block"), MORTAR, null),
        new SkillPalette.Swap(Id.minecraft("dust"), BLUEPRINT, null))));
    for (Id cue : cueIds()) {
      declarations.cue(cue, CueSource.renderer());
    }
    for (Binding binding : BINDINGS) {
      declarations.binding(binding);
    }
    declarations.motion(ELEVATOR_RIDE, ArchitectKernels.elevatorRide(AdaptIds.Blocks.ELEVATOR, 0.9D, 64));
    declarations.motion(BOUNCE_PAD, ArchitectKernels.bounceOn(AdaptIds.Blocks.FOUNDATION, 0.4D, 0.8D, 0.75D));
  }

  /** Every cue id the skill declares, in declaration order. */
  public static List<Id> cueIds() {
    return List.of(Cues.FOUNDATION_FORM, Cues.SIGNAL_ARC, Cues.LIFT, Cues.ROTATE, Cues.SCAFFOLD_DISSOLVE,
        Cues.STEADY_CHALK, Cues.FILL_WAVE, Cues.UNDO, Cues.SLAB_RIPPLE, Cues.STRAP_FADE, Cues.BUBBLE_POCKET,
        Cues.COMBO_POP, Cues.BUILD_MEMORY, Cues.ECHO_MASON, Cues.HELD_MOMENT, Cues.DRAIN, Cues.FREE_CLIMB, Cues.STONE_CHIP,
        Cues.CYCLONE_ARC, Cues.BAR_RING, Cues.BASALT_CRUST, Cues.EMBER_TRAIL, Cues.MARROW_KNIT,
        Cues.SHAPE_TWEEN, Cues.SPEED_STREAK, Cues.BRAMBLE, Cues.TINCTURE_STAIN, Cues.WARD_OVERLAY,
        Cues.SOUND_RING, Cues.SIGHT_CUT, Cues.CUTTING_ON_THE_FLY, Cues.FELLING_LINE, Cues.STAKE_RING, Cues.CLEARCUT, Cues.BELL_JAR, Cues.DISTILLERY_ROW, Cues.BUBBLE_SHAFT, Cues.KILN_GLOW, Cues.CRUMBLE, Cues.KNUCKLE_POP,
        Cues.LIFT_ARRIVE, Cues.SCAFFOLD_SET, Cues.REFUND_GLINT, Cues.CUT_AND_FILL, Cues.FACE_CARVE, Cues.STONEBOUND, Cues.JOURNEYMAN_GOLEM, Cues.MASONRY_PLATING,
        Cues.GLASS_LIFT, Cues.DEMOLISH_POP, Cues.SLIDE_WALL, Cues.SUPPLY_FLICK, Cues.SAVANT_BLADE, Cues.PLACEMENT_LAND,
        Cues.SIGNAL_BIND, Cues.REMOTE_SPARK, Cues.FOUNDATION_FADE, Cues.FOUNDATION_SPENT, Cues.FOUNDATION_READY,
        Cues.KENNEL_REST, Cues.SPOIL_LINE, Cues.BERM_WAVE, Cues.THORN_PRICK, Cues.HEADWALL, Cues.TROPHY_HALL, Cues.MARKING_STONE,
        Cues.MORTAR_PUFF, Cues.BRICK_EMBERS, Cues.SKIRMISH_TRAIL, Cues.SKIRMISH_REFUND, Cues.BRICK_LAUNCH,
        Cues.BRICK_IMPACT, Cues.DEMOLISH_TAG, Cues.LIFT_DEPART, Cues.SCAFFOLD_WARN, Cues.SCAFFOLD_DENIED,
        Cues.REMOTE_FIZZLE, Cues.HOD_CALL, Cues.SALVAGE_RIGHTS, Cues.FIELD_SKETCHES, Cues.VILLAGE_FOUNDER, Cues.HIGH_BUILD,
        Cues.TINCTURE_SET, Cues.BRACE_SET, Cues.WARD_SET, Cues.ELEVATOR_TEAR,
        Cues.POCKET_TOPUP, Cues.RIFT_PLACE, Cues.PLANTED_RAMPART, Cues.BASTION_STEP, Cues.COUNTER_VOLLEY,
        Cues.SCAFFOLD_POCKET, Cues.BREAKDOWN_CHARGE, Cues.WORKSHOP_WALLS,
        Cues.GRAND_LIBRARY, Cues.ENCHANTED_PAVING, Cues.INSCRIBED_HALLS,
        Cues.FIELD_PLAN, Cues.GREENHOUSE, Cues.WALL_SLAM);
  }

  private static Binding bind(Id id, VanillaAction follows, Gesture gesture, Id... owners) {
    Binding.Builder builder = Binding.builder(id, follows).category(SKILL).gesture(gesture);
    for (Id owner : owners) {
      builder.owner(owner);
    }
    return builder.build();
  }
}
