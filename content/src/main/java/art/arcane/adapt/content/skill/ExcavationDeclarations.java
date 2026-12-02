package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.excavation.upgraded.GradingStakes;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.api.declare.ItemComponent;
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
  public static final Binding BURROW = bind(ExcavationMotion.BURROW_BINDING, VanillaAction.USE,
      Id.adapt("excavation/burrow"));
  public static final Binding EARTH_MOVER = bind(ExcavationMotion.EARTH_MOVER_BINDING, VanillaAction.USE,
      Id.adapt("excavation/earth_mover"), Id.adapt("excavation/upgrade/landshaper"),
      BindingOwners.pair("excavation", "chronos", AbilitySlot.SECOND), BindingOwners.pair("excavation", "kinetics", AbilitySlot.FIRST), BindingOwners.pair("excavation", "stealth", AbilitySlot.THIRD),
      BindingOwners.pair("excavation", "agility", AbilitySlot.THIRD), BindingOwners.pair("excavation", "ranged", AbilitySlot.SECOND), BindingOwners.pair("excavation", "golemancy", AbilitySlot.SECOND));
  public static final Binding SHAFT_SPRING = bind(ExcavationMotion.SHAFT_SPRING_BINDING, VanillaAction.JUMP,
      BindingOwners.pair("excavation", "agility", AbilitySlot.FIRST));
  public static final Binding ENDER_RISE = bind(ExcavationMotion.ENDER_RISE_BINDING, VanillaAction.SNEAK,
      BindingOwners.pair("excavation", "rift", AbilitySlot.FIRST));
  public static final Binding OMNI_SPLIT = bind(Id.adapt("excavation/omni_split"), VanillaAction.DROP,
      Id.adapt("excavation/omnitool"));
  public static final Binding SPELUNKER = bind(Id.adapt("excavation/spelunker"), VanillaAction.SNEAK,
      Id.adapt("excavation/spelunker"));

  /** The OMNI tool's slots: used, base room and extra room from Masterwork Merge, drawn as a bar under the name. */
  public static final ItemComponent.Definition<int[]> OMNI_SLOTS = ItemComponent.of(Id.adapt("excavation/omni_slots"),
      DataCodecs.INT_ARRAY, ExcavationDeclarations::slotBar);

  public static final Id POUR_SOUND = Id.adapt("excavation.pour");
  public static final Id PING_SOUND = Id.adapt("excavation.ping");

  /** Every Excavation cue, by name under {@code adapt:excavation/}. */
  public static final List<String> CUES = List.of(
      "sonar", "seismic_ping", "burrow", "earth_pillar", "landshaper_slam", "treasure", "grave_rise", "clod_impact",
      "omni_mode", "ambush_launch", "buried_curse", "curse_surface", "dirt_ballast", "dirt_smear", "dive_burrow", "dry_dig",
      "ender_ripple", "ground_heave", "ground_listener", "heavy_landing", "held_gravel", "hanging_launch",
      "pit_snare", "rooted_launch", "shaft_spring", "shield_foxhole", "silt_cloud", "sinkhole", "survey_line",
      "foundation_pour", "mixed_face", "unbroken_chime", "furrow", "spoil_merge", "mud_coat", "soft_cushion",
      "ashen_cushion", "magma_lick", "haste_chips", "haste_tier", "wet_dig", "mud_fleck", "bone_trail", "bone_payout",
      "soul_shaft", "potion_splash", "enchant_clod", "burning_clod", "rune_surface", "trench_shove", "tool_strain",
      "shaft_floor", "shaft_dig", "drop_catch", "drop_overflow", "grave_soul", "bone_unearth", "haste_onset",
      "wet_onset", "sonar_fizzle", "omni_split", "omni_merge", "grade_settle", "barb_shred", "focused_strike",
      "ender_lift", "clod_ricochet", "mud_splat", "plague_seep", "grave_return");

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
    for (Binding binding : List.of(BURROW, EARTH_MOVER, SHAFT_SPRING, ENDER_RISE, OMNI_SPLIT, SPELUNKER)) {
      declarations.binding(binding);
    }

    declarations.motion(ExcavationMotion.BURROW_DESCENT, ExcavationMotion.BURROW);
    declarations.motion(ExcavationMotion.SHAFT_SPRING, ExcavationMotion.SPRING);
    declarations.motion(ExcavationMotion.GROUND_HEAVE, ExcavationMotion.HEAVE);
    declarations.motion(ExcavationMotion.DIGGING_STRIDE, ExcavationMotion.STRIDE);
    declarations.motion(ExcavationMotion.DIVE_BURROW, ExcavationMotion.DIVE);
    declarations.motion(ExcavationMotion.ENDER_RISE, ExcavationMotion.RISE);

    for (String cue : CUES) {
      declarations.cue(ExcavationFidelity.cueId(cue), CueSource.renderer());
    }

    declarations.sound(new SoundDefinition(AdaptIds.Sounds.EXCAVATION_TREASURE,
        Id.minecraft("item.brush.brushing.sand.complete")));
    declarations.sound(new SoundDefinition(POUR_SOUND, Id.minecraft("block.mud.place")));
    declarations.sound(new SoundDefinition(PING_SOUND, Id.minecraft("block.note_block.chime")));

    declarations.effect(SUSPENDED);
    declarations.component(SwordCoats.COAT);
    declarations.component(OMNI_SLOTS);
    declarations.block(STAKE);
    declarations.block(DRY_AIR);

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
