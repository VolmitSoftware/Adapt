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
import art.arcane.adapt.content.adaptation.herbalism.HerbalismMotion;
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
      .state("facing", 4)
      .build();
  /** Mushroom Wall's blocks: no drops, grown row by row, wilting in their last second. */
  public static final CustomBlock.Definition<CustomBlock.Plain> MUSHROOM_WALL = CustomBlock
      .builder(AdaptIds.Blocks.MUSHROOM_WALL, Id.minecraft("red_mushroom_block"))
      .temporary()
      .state("phase", 3)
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

  /** Every Herbalism cue, by name under {@code adapt:herbalism/}. */
  public static final Binding DRIFT = Binding.builder(HerbalismMotion.DRIFT_BINDING, VanillaAction.SNEAK)
      .category(HerbalismFidelity.SKILL).gesture(Gesture.HOLD).owner(BindingOwners.pair("herbalism", "chronos", AbilitySlot.THIRD)).build();
  public static final Binding COMPOST_CASCADE = bind("compost_cascade", Id.adapt("herbalism/compost_cascade"),
      BindingOwners.pair("herbalism", "chronos", AbilitySlot.FIRST), BindingOwners.pair("herbalism", "crafting", AbilitySlot.THIRD), BindingOwners.pair("herbalism", "enchanting", AbilitySlot.SECOND),
      BindingOwners.pair("herbalism", "golemancy", AbilitySlot.SECOND), BindingOwners.pair("herbalism", "rift", AbilitySlot.SECOND), BindingOwners.pair("herbalism", "seaborne", AbilitySlot.SECOND),
      BindingOwners.pair("herbalism", "tragoul", AbilitySlot.FIRST));
  public static final Binding SEED_SOWER = bind("seed_sower", Id.adapt("herbalism/seed_sower"),
      BindingOwners.pair("herbalism", "architect", AbilitySlot.SECOND), BindingOwners.pair("herbalism", "excavation", AbilitySlot.SECOND));
  public static final Binding NYLIUM_BLOOM = bind("nylium_bloom", BindingOwners.pair("herbalism", "nether", AbilitySlot.SECOND));

  public static final List<String> CUES = List.of(
      "grow", "replant", "harvest_sweep", "cascade_wave", "spore_creep", "pollen_trail", "echo_swing",
      "rift_harvest", "shepherds_field", "roots", "fungus_build", "blood_seep", "leaf_tuft", "spore_cloud",
      "glint", "rooted_landing", "sprout_puff", "leaf_trail", "oven_puff", "xp_fold", "hippo_meal", "compost_fill", "bale", "swarm_veil", "sting", "nylium_bloom",
      "spore_wall", "blood_absorb", "pumpkin_wake", "forager_rush", "rain_shield", "night_snack", "moss_bloom", "moss_creep",
      "flower_lure", "scarecrow", "pollinate", "bee_pulse", "cascade_ring", "compost_ready", "leaf_compost", "valuable",
      "first_craft", "catch_pluck", "pocket_full", "hunger_guard", "hunger_break", "seed_land", "bloom_front",
      "bloom_settle", "bloom_fail", "bloom_charge", "cave_ripen", "drift_lift", "spring_coil", "breath_refill",
      "vine_drape", "lore_glean", "sidestep_scuff", "melon_split", "canopy_shake", "planted_grip", "stance_brace",
      "breakfast_dash", "arrow_pulse", "supper_heal", "till_scrape", "cloud_pulse", "steep_swirl", "vine_snare",
      "thorn_prick", "warm_fists", "graze_heal", "seed_sow");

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
    for (Binding binding : List.of(DRIFT, COMPOST_CASCADE, SEED_SOWER, NYLIUM_BLOOM)) {
      declarations.binding(binding);
    }

    declarations.motion(HerbalismMotion.DANDELION_DRIFT, HerbalismMotion.DRIFT);
    declarations.motion(HerbalismMotion.HUNGRY_SIDESTEP, HerbalismMotion.SIDESTEP);
    declarations.motion(HerbalismMotion.GROWN_FOOTHOLDS, HerbalismMotion.FOOTHOLDS);

    for (String cue : CUES) {
      declarations.cue(HerbalismFidelity.cueId(cue), CueSource.renderer());
    }

    declarations.block(SCARECROW);
    declarations.block(MUSHROOM_WALL);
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

  private static Binding bind(String name, Id... owners) {
    Binding.Builder builder = Binding.builder(Id.adapt("herbalism/" + name), VanillaAction.USE)
        .category(HerbalismFidelity.SKILL);
    for (Id owner : owners) {
      builder.owner(owner);
    }
    return builder.build();
  }
}
