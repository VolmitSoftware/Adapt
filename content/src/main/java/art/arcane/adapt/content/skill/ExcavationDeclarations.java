package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.excavation.upgraded.GradingStakes;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationMotion;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.excavation.ClawUp;
import art.arcane.adapt.content.mutation.pairs.excavation.PloughRun;
import art.arcane.adapt.content.mutation.pairs.excavation.SlideSlam;
import art.arcane.adapt.content.mutation.pairs.excavation.SwordCoats;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** What Excavation declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class ExcavationDeclarations {
  /** Grading Stakes' corner markers. */
  public static final CustomBlock.Definition<CustomBlock.Plain> STAKE = CustomBlock
      .builder(AdaptIds.Blocks.STAKE, Id.minecraft("oak_fence"))
      .temporary()
      .noItem()
      .noCollision()
      .build();
  /** A dug cell that holds water back: no collision, fluid-proof, gone on its own tick. */
  public static final CustomBlock.Definition<CustomBlock.Plain> DRY_AIR = CustomBlock
      .builder(AdaptIds.Blocks.DRY_AIR, Id.minecraft("air"))
      .temporary()
      .noItem()
      .noCollision()
      .build();
  /** Hanging Launch: gravity off at the top of the arc. */
  public static final CustomEffect.Definition SUSPENDED = CustomEffect
      .builder(AdaptIds.Effects.SUSPENDED, Id.minecraft("levitation"))
      .category(EffectCategory.HARMFUL)
      .color(new Rgb(150, 120, 90))
      .build();
  public static final Binding ENDER_RISE = bind(ExcavationMotion.ENDER_RISE_BINDING, VanillaAction.SNEAK,
      BindingOwners.pair("excavation", "rift", AbilitySlot.FIRST));
  /**
   * Swap-hands with a shovel in the main hand, not sneaking, for the Excavation pair ability in the slot that owns it;
   * the sneaking press goes to the Spoil Satchel.
   */
  public static final Binding SPADE = bind(Id.adapt("excavation/spade"), VanillaAction.SWAP_HANDS,
      BindingOwners.pair("excavation", "axes", AbilitySlot.FIRST),
      BindingOwners.pair("excavation", "brewing", AbilitySlot.THIRD),
      BindingOwners.pair("excavation", "crafting", AbilitySlot.FIRST),
      BindingOwners.pair("excavation", "crafting", AbilitySlot.SECOND),
      BindingOwners.pair("excavation", "discovery", AbilitySlot.THIRD),
      BindingOwners.pair("excavation", "enchanting", AbilitySlot.THIRD),
      BindingOwners.pair("excavation", "golemancy", AbilitySlot.THIRD),
      BindingOwners.pair("excavation", "herbalism", AbilitySlot.SECOND),
      BindingOwners.pair("excavation", "hunter", AbilitySlot.THIRD),
      BindingOwners.pair("excavation", "rift", AbilitySlot.FIRST),
      BindingOwners.pair("excavation", "stealth", AbilitySlot.SECOND));
  public static final Binding OMNI_SPLIT = bind(Id.adapt("excavation/omni_split"), VanillaAction.DROP,
      Id.adapt("excavation/omnitool"));
  public static final Binding SPELUNKER = bind(Id.adapt("excavation/spelunker"), VanillaAction.SNEAK,
      Id.adapt("excavation/spelunker"));

  /** The OMNI tool's slots: used, base room and extra room from Masterwork Merge, drawn as a bar under the name. */
  public static final ItemComponent.Definition<int[]> OMNI_SLOTS = ItemComponent.of(Id.adapt("excavation/omni_slots"),
      DataCodecs.INT_ARRAY, ExcavationDeclarations::slotBar);

  public static final Id POUR_SOUND = Id.adapt("excavation.pour");
  public static final Id PING_SOUND = Id.adapt("excavation.ping");

  /** Grit that hangs still under gravel held in place. */
  public static final ParticleDefinition HELD_GRIT = new ParticleDefinition(Id.adapt("held_grit"), "held_grit",
      ParticleDefinition.Motion.GLINT, 14, 0.05F, 0.03F, ParticleDefinition.Tint.NONE, false, Particles.WHITE_ASH);

  /** One stretch of the ore sonar's front, laid along it on the rock it crosses. */
  public static final ParticleDefinition SONAR_STREAK = new ParticleDefinition(Id.adapt("sonar_streak"), "streak",
      ParticleDefinition.Motion.STREAK, 7, 0.3F, 0.3F, ParticleDefinition.Tint.CALLER, true, Particles.WAX_OFF);

  /** Every Excavation cue, by name under {@code adapt:excavation/}. */
  public static final List<String> CUES = List.of(
      "sonar", "seismic_ping", "burrow", "earth_pillar", "landshaper_slam", "treasure", "grave_rise", "clod_impact",
      "omni_mode", "ambush_launch", "curse_surface", "dirt_ballast", "dirt_smear", "dry_dig",
      "ender_ripple", "ground_listener", "echo_dig", "hanging_launch",
      "pit_snare", "still_earth", "shaft_spring", "silt_cloud", "sinkhole",
      "foundation_pour", "mixed_face", "deep_time", "furrow", "mud_coat", "soft_cushion",
      "ashen_cushion", "magma_lick", "haste_chips", "haste_tier", "wet_dig", "mud_fleck", "bone_trail", "bone_payout",
      "soul_shaft", "laced_slam", "steeped_spoil", "vitriol", "enchant_clod", "burning_clod", "rune_surface", "tool_strain",
      "shaft_floor", "shaft_dig", "drop_catch", "drop_overflow", "grave_soul", "bone_unearth", "haste_onset",
      "wet_onset", "sonar_fizzle", "omni_split", "omni_merge", "grade_settle", "focused_strike",
      "ender_lift", "clod_ricochet", "mud_splat", "plague_seep", "grave_return", "hanging_glint",
      "field_kiln", "spoil_satchel", "buried_charge", "mud_strike", "plague_clot", "claw_up", "plough_run", "slide_slam", "lift_shaft", "room_cut",
      "thrown_spade", "widowmaker", "felling_slam", "counter_heave", "rampart", "dug_in", "earthwork_crew", "pitch_to_the_guard", "clay_sentinel");

  private ExcavationDeclarations() {
  }

  static List<String> slotBar(int[] slots) {
    if (slots.length < 3) {
      return List.of();
    }
    int used = Math.max(0, slots[0]);
    int base = Math.max(0, slots[1]);
    int room = base + Math.max(0, slots[2]);
    StringBuilder bar = new StringBuilder("<dark_gray>[");
    for (int slot = 0; slot < Math.max(room, used); slot++) {
      boolean extra = slot >= base;
      boolean filled = slot < used;
      bar.append(extra ? (filled ? "<gold>" : "<yellow>") : (filled ? "<green>" : "<dark_gray>"))
          .append(filled ? "\u25A0" : "\u25A1");
    }
    return List.of(bar.append("<dark_gray>]").toString());
  }

  public static void declare(Declarations declarations) {
    declarations.item(GradingStakes.ITEM);
    for (Binding binding : List.of(ENDER_RISE, SPADE, OMNI_SPLIT, SPELUNKER)) {
      declarations.binding(binding);
    }

    declarations.motion(ExcavationMotion.BURROW_DESCENT, ExcavationMotion.BURROW);
    declarations.motion(ExcavationMotion.SHAFT_SPRING, ExcavationMotion.SPRING);
    declarations.motion(ClawUp.KERNEL, ExcavationMotion.CLIMB);
    declarations.motion(PloughRun.KERNEL, ExcavationMotion.PLOUGH);
    declarations.motion(SlideSlam.KERNEL, ExcavationMotion.SLIDE_CARRY);
    declarations.motion(ExcavationMotion.DIVE_BURROW, ExcavationMotion.DIVE);
    declarations.motion(ExcavationMotion.ENDER_RISE, ExcavationMotion.RISE);

    for (String cue : CUES) {
      declarations.cue(ExcavationFidelity.cueId(cue), CueSource.renderer());
    }

    declarations.sound(new SoundDefinition(POUR_SOUND, Id.minecraft("block.mud.place")));
    declarations.sound(new SoundDefinition(PING_SOUND, Id.minecraft("block.note_block.chime")));

    declarations.effect(SUSPENDED);
    declarations.component(SwordCoats.COAT);
    declarations.component(OMNI_SLOTS);
    declarations.block(STAKE);
    declarations.block(DRY_AIR);
    declarations.particle(HELD_GRIT);
    declarations.particle(SONAR_STREAK);

    declarations.palette(new SkillPalette(ExcavationFidelity.SKILL, List.of(
        new SkillPalette.Swap(Id.minecraft("block"), Id.adapt("dirt_clod"), null),
        new SkillPalette.Swap(Id.minecraft("item"), Id.adapt("dirt_clod"), null),
        new SkillPalette.Swap(Id.minecraft("cloud"), Id.adapt("dirt_clod"), new Rgb(150, 120, 90)),
        new SkillPalette.Swap(Id.minecraft("item_slime"), Id.adapt("mud"), null),
        new SkillPalette.Swap(Id.minecraft("splash"), Id.adapt("mud"), new Rgb(90, 70, 55)),
        new SkillPalette.Swap(Id.minecraft("ash"), Id.adapt("bone_dust"), null),
        new SkillPalette.Swap(Id.minecraft("white_ash"), Id.adapt("bone_dust"), null),
        new SkillPalette.Swap(Id.minecraft("wax_on"), Id.adapt("ore_glint"), null),
        new SkillPalette.Swap(Id.minecraft("end_rod"), Id.adapt("ore_glint"), null))));
  }

  private static Binding bind(Id id, VanillaAction action, Id... owners) {
    Binding.Builder builder = Binding.builder(id, action).category(ExcavationFidelity.SKILL);
    for (Id owner : owners) {
      builder.owner(owner);
    }
    return builder.build();
  }
}
