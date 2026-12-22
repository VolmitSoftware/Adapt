package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.herbalism.upgraded.Scarecrow;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.mutation.pairs.herbalism.Thistledown;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.data.DataCodec;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;
import java.util.UUID;

/** What Herbalism declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class HerbalismDeclarations {
  /** A scarecrow's harvests and wear, kept on its block. */
  public record ScarecrowData(int harvests, int wear) {
  }

  private static final DataCodec<ScarecrowData> SCARECROW_CODEC = DataCodecs.map(DataCodecs.INT_ARRAY,
      (ScarecrowData data) -> new int[]{data.harvests(), data.wear()},
      (int[] raw) -> new ScarecrowData(raw.length > 0 ? raw[0] : 0, raw.length > 1 ? raw[1] : 0));

  /** Harvest Moon's scarecrow, which keeps its own count and wear. */
  public static final CustomBlock.Definition<ScarecrowData> SCARECROW = CustomBlock
      .builder(AdaptIds.Blocks.SCARECROW, Id.minecraft("hay_block"), SCARECROW_CODEC, new ScarecrowData(0, 0))
      .seeThrough()
      .state("facing", 4)
      .build();
  /** Who grew a crop: Forager's Edge and Homegrown Heads read it from the stack. */
  public static final ItemComponent.Definition<UUID> HOMEGROWN = ItemComponent.of(AdaptIds.Components.HOMEGROWN,
      DataCodecs.UUID_STRING);
  /** Who cooked a meal: Hand-Baked Meals reads it when it is eaten. */
  public static final ItemComponent.Definition<UUID> HANDMADE = ItemComponent.of(AdaptIds.Components.HANDMADE,
      DataCodecs.UUID_STRING, HerbalismDeclarations::crafter);

  /** The yield a crop's Heirloom bank adds, in percent, shown on the swept produce. */
  public static final ItemComponent.Definition<Integer> HEIRLOOM_BANK = ItemComponent.of(Id.adapt("heirloom_bank"),
      DataCodecs.INT);

  public static final Binding THISTLEDOWN = Binding.builder(Thistledown.BINDING, VanillaAction.JUMP)
      .category(HerbalismFidelity.SKILL).gesture(Gesture.HOLD).owner(BindingOwners.pair("herbalism", "agility", AbilitySlot.SECOND)).build();

  /** Every Herbalism cue, by name under {@code adapt:herbalism/}. */
  public static final List<String> CUES = List.of(
      "grow", "replant", "harvest_sweep", "cascade_wave", "spore_creep", "pollen_trail", "echo_swing",
      "rift_harvest", "shepherds_field", "hollow_hunger", "leaf_tuft",
      "glint", "rooted_landing", "sprout_puff", "fieldfletch", "herbal_temper", "green_poultice", "hippo_meal", "first_taste", "swarm_veil", "sting",
      "blood_absorb", "straw_frame", "wild_vigor", "rain_shield", "night_snack", "moss_bloom",
      "flower_lure", "scarecrow", "pollinate", "bee_pulse", "cascade_ring", "compost_ready", "leaf_compost", "valuable",
      "spin_silk", "cap_pair", "mycelium", "grass_blades",
      "catch_pluck", "pocket_full", "hunger_guard", "hunger_break", "seed_land", "bloom_front",
      "bloom_settle", "bloom_fail", "bloom_charge", "cave_ripen", "breath_refill",
      "lore_glean", "cleavers_supper", "honeyed_edge", "planted_grip", "stance_brace",
      "arrow_pulse", "supper_heal", "steep_swirl", "vine_snare",
      "leash_ivy", "warm_fists", "graze_heal", "seed_sow", "lumber_moon", "miners_lunch",
      "second_helping", "spellseed", "bramble_mail", "iron_granary", "granary_fed", "void_compost", "fish_compost", "grave_compost", "blood_feed",
      "bees_rise", "bees_settle", "swarm_patch", "warm_flush", "warm_knuckle", "planted_feet",
      "vine_lash", "bulrush", "coiled_gut", "coiled_gut_store",
      "trail_mix", "thistledown", "canopy_spring",
      "grafted_template", "overgrowth", "living_mortar",
      "hedgerow", "gut_guard", "spore_boss", "spore_boss_buds",
      "fermented_gut", "physic_garden",
      "sap_clock", "sap_clock_shot", "autumn_fuse", "autumn_fuse_aged", "deferred_wounds", "deferred_wounds_paid",
      "terroir", "whispering_grass", "tasting_heart",
      "earthen_gut", "sod_mortar", "rootway",
      "wither_garden", "twisting_ascent", "kindling_field");

  private HerbalismDeclarations() {
  }

  /** The handmade stamp's tooltip line: who crafted the stack, by name while they are online. */
  static List<String> crafter(UUID crafter) {
    PlayerRef maker = AdaptApi.platform().host().player(crafter);
    String line = maker == null ? Text.key("adapt.items.handmade.anonymous").resolve()
        : Text.key("adapt.items.handmade.crafter").with("crafter", maker.name()).resolve();
    return List.of(TextFormat.GRAY + line);
  }

  public static void declare(Declarations declarations) {
    declarations.item(Scarecrow.ITEM);
    declarations.binding(THISTLEDOWN);
    declarations.motion(Thistledown.KERNEL, AgilityKernels.drift(Thistledown.BINDING));

    for (String cue : CUES) {
      declarations.cue(HerbalismFidelity.cueId(cue), CueSource.renderer());
    }

    declarations.block(SCARECROW);
    declarations.component(HOMEGROWN);
    declarations.component(HANDMADE);
    declarations.component(HEIRLOOM_BANK);

    declarations.palette(new SkillPalette(HerbalismFidelity.SKILL, List.of(
        new SkillPalette.Swap(Id.minecraft("happy_villager"), Id.adapt("sprout"), null),
        new SkillPalette.Swap(Id.minecraft("composter"), Id.adapt("sprout"), new Rgb(120, 170, 60)),
        new SkillPalette.Swap(Id.minecraft("spore_blossom_air"), Id.adapt("pollen"), null),
        new SkillPalette.Swap(Id.minecraft("falling_spore_blossom"), Id.adapt("pollen"), null),
        new SkillPalette.Swap(Id.minecraft("mycelium"), Id.adapt("spore"), null),
        new SkillPalette.Swap(Id.minecraft("crimson_spore"), Id.adapt("spore"), null),
        new SkillPalette.Swap(Id.minecraft("warped_spore"), Id.adapt("spore"), null),
        new SkillPalette.Swap(Id.minecraft("cherry_leaves"), Id.adapt("leaf_fall"), null),
        new SkillPalette.Swap(Id.minecraft("crit"), Id.adapt("leaf_fall"), new Rgb(150, 200, 80)))));
  }
}
