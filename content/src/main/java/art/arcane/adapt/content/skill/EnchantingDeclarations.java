package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.signature.RunedReforge;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** What Enchanting declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class EnchantingDeclarations {
  public static final Id SKILL = Id.adapt("enchanting");

  public static final Id CUE_QUICK_ENCHANT = cue("quick_enchant");
  public static final Id CUE_REROLL = cue("reroll");
  public static final Id CUE_ATTUNE = cue("attune");
  public static final Id CUE_GLYPH_STREAM = cue("glyph_stream");
  public static final Id CUE_ECHO_FLARE = cue("echo_flare");
  public static final Id CUE_BLOOD_OFFER = cue("blood_offer");
  public static final Id CUE_RUNED_REFORGE = cue("runed_reforge");
  public static final Id CUE_SOUL_RIFT = cue("soul_rift");
  public static final Id CUE_GLYPH_BURN = cue("glyph_burn");
  public static final Id CUE_GLYPH_TRAIL = cue("glyph_trail");
  public static final Id CUE_FEED = cue("feed");
  public static final Id CUE_LAPIS_POP = cue("lapis_pop");
  public static final Id CUE_XP_SWIRL = cue("xp_swirl");
  public static final Id CUE_GRIND_GATHER = cue("grind_gather");
  public static final Id CUE_REBIND = cue("rebind");
  public static final Id CUE_SIPHON = cue("siphon");
  public static final Id CUE_INFUSION = cue("infusion");
  public static final Id CUE_SHATTER = cue("shatter");
  public static final Id CUE_GEAR_GLYPHS = cue("gear_glyphs");
  public static final Id CUE_THORN_BURST = cue("thorn_burst");
  public static final Id CUE_RUNE_PULSE = cue("rune_pulse");
  public static final Id CUE_RUNIC_NOVA = cue("runic_nova");
  public static final Id CUE_RUNE_STAGE = cue("rune_stage");
  public static final Id CUE_SHARD_GATHER = cue("shard_gather");
  public static final Id CUE_SOUL_MARK = cue("soul_mark");
  public static final Id CUE_SOUL_SAVED = cue("soul_saved");
  public static final Id CUE_ATTUNE_COMMIT = cue("attune_commit");
  public static final Id CUE_ECHO_CHARGE = cue("echo_charge");
  public static final Id CUE_PAGE_SETTLE = cue("page_settle");
  public static final Id CUE_SOULFORGED_SHED = cue("soulforged_shed");
  public static final Id CUE_SOULFORGED_AWAKE = cue("soulforged_awake");
  public static final Id CUE_HAND_WORK = cue("hand_work");
  public static final Id CUE_GOLEM_INSCRIBE = cue("golem_inscribe");
  public static final Id CUE_ORB_BANK = cue("orb_bank");
  public static final Id CUE_COLLAR_BIND = cue("collar_bind");
  public static final Id CUE_ASCENDANT_DRAUGHT = cue("ascendant_draught");
  public static final Id CUE_COATED_STEEL = cue("coated_steel");
  public static final Id CUE_RUNED_SPLASH = cue("runed_splash");
  public static final Id CUE_HEX_LIFT = cue("hex_lift");
  public static final Id CUE_HEX_STRIKE = cue("hex_strike");
  public static final Id CUE_WARD_INSCRIBE = cue("ward_inscribe");
  public static final Id CUE_SEEK_BIND = cue("seek_bind");
  public static final Id CUE_SEEK_PULSE = cue("seek_pulse");
  public static final Id CUE_RUNE_LINK = cue("rune_link");
  public static final Id CUE_SHIELD_RUNES = cue("shield_runes");
  public static final Id CUE_SIPHON_BOOK = cue("siphon_book");
  public static final Id CUE_MACE_WEIGHT = cue("mace_weight");
  public static final Id CUE_GRAVITY_WELL = cue("gravity_well");
  public static final Id CUE_JOUST = cue("joust");
  public static final Id CUE_JOUST_HIT = cue("joust_hit");
  public static final Id CUE_SEED_FORTUNE = cue("seed_fortune");
  public static final Id CUE_KNUCKLE_INK = cue("knuckle_ink");
  public static final Id CUE_SHADOW_OFFER = cue("shadow_offer");
  public static final Id CUE_RIFT_REND = cue("rift_rend");
  public static final Id CUE_RIFT_REND_LAND = cue("rift_rend_land");
  public static final Id CUE_PEARL_STRIKE = cue("pearl_strike");
  public static final Id CUE_PEARL_STRIKE_HIT = cue("pearl_strike_hit");
  public static final Id CUE_OMNI_BIND = cue("omni_bind");
  public static final Id CUE_RUIN_OFFER = cue("ruin_offer");
  public static final Id CUE_ENCHANT_SPARK = cue("enchant_spark");
  public static final Id CUE_HIGH_ENCHANT = cue("high_enchant");
  public static final Id CUE_WARD_FLASH = cue("ward_flash");
  public static final Id CUE_WIDE_SCRIPT = cue("wide_script");
  public static final Id CUE_SILKEN_ERASURE = cue("silken_erasure");
  public static final Id CUE_SPELL_WARD = cue("spell_ward");
  public static final Id CUE_SIGIL_CIRCLE = cue("sigil_circle");
  public static final Id CUE_ORE_FEED = cue("ore_feed");
  public static final Id CUE_CATCH_FEED = cue("catch_feed");
  public static final Id CUE_BRED_FEED = cue("bred_feed");
  public static final Id CUE_GOLEM_TOOLING = cue("golem_tooling");
  public static final Id CUE_SIPHON_NOTCH = cue("siphon_notch");
  public static final Id CUE_FIREPROOF_BOND = cue("fireproof_bond");
  public static final Id CUE_THORN_BINDING = cue("thorn_binding");
  public static final Id CUE_THORNY_KNUCKLES = cue("thorny_knuckles");
  public static final Id CUE_KNUCKLE_INK_HELD = cue("knuckle_ink_held");
  public static final Id CUE_KNUCKLE_INK_HIT = cue("knuckle_ink_hit");
  public static final Id CUE_RUIN_ATTUNE = cue("ruin_attune");
  public static final Id CUE_WINDCUT = cue("windcut");
  public static final Id CUE_WINDCUT_HIT = cue("windcut_hit");
  public static final Id CUE_UPDRAFT_EDGE = cue("updraft_edge");
  public static final Id CUE_UPDRAFT_REFUND = cue("updraft_refund");
  public static final Id CUE_BLUR_WARD = cue("blur_ward");
  public static final Id CUE_SUNDER_RUNE = cue("sunder_rune");
  public static final Id CUE_RUNIC_HURL = cue("runic_hurl");
  public static final Id CUE_RING_COUNT = cue("ring_count");
  public static final Id CUE_STASIS_SCRIPT = cue("stasis_script");
  public static final Id CUE_STASIS_SCRIPT_PULSE = cue("stasis_script_pulse");
  public static final Id CUE_REPLAYED_RUNES = cue("replayed_runes");
  public static final Id CUE_REPLAYED_RUNES_HIT = cue("replayed_runes_hit");
  public static final Id CUE_REPLAYED_RUNES_REFUND = cue("replayed_runes_refund");
  public static final Id CUE_QUICKENED_EDGE = cue("quickened_edge");

  public static final Id LAYER_HEX_FIST = LayerLook.declare(layer("hex_fist"), LayerLook.NONE);

  public static final String MARK_CHANNEL_RUNE_READER = "enchanting-rune-reader";
  public static final String MARK_CHANNEL_FORTUNE = "enchanting-fortune-seeds";

  public static final Binding TOME_SPLIT = bind(Id.adapt("enchanting/tome_split"), VanillaAction.DROP,
      Id.adapt("enchanting/tome_rebinding"));
  public static final Binding HAND_SPLIT = bind(Id.adapt("enchanting/hand_split"), VanillaAction.DROP,
      Id.adapt("enchanting/upgrade/arcane_hand"));

  public static final ItemComponent.Definition<String> SOUL_LINK =
      ItemComponent.of(AdaptIds.Components.SOUL_LINK, DataCodecs.STRING);
  public static final ItemComponent.Definition<int[]> ECHO_CHARGE =
      ItemComponent.of(Id.adapt("echo_charge"), DataCodecs.INT_ARRAY);
  public static final ItemComponent.Definition<String> ASCENSION =
      ItemComponent.of(Id.adapt("ascension"), DataCodecs.STRING);
  public static final ItemComponent.Definition<String> TROPHY_BANE =
      ItemComponent.of(Id.adapt("trophy_bane"), DataCodecs.STRING);
  public static final ItemComponent.Definition<String> SEEKING =
      ItemComponent.of(Id.adapt("seeking"), DataCodecs.STRING);
  /** Omni Binding: the enchanted tools inside an OMNI tool, one tooltip line each. */
  public static final ItemComponent.Definition<String> BOUND_TOOLS = ItemComponent.of(Id.adapt("bound_tools"),
      DataCodecs.STRING, (String bound) -> List.of(bound.split("\n")));
  public static final ItemComponent.Definition<String> RELIC =
      ItemComponent.of(Id.adapt("relic"), DataCodecs.STRING);
  public static final ItemComponent.Definition<String> FORTUNE_SEED =
      ItemComponent.of(Id.adapt("fortune_seed"), DataCodecs.STRING);

  private EnchantingDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.item(RunedReforge.RunedBook.ITEM);
    for (Id id : List.of(CUE_QUICK_ENCHANT, CUE_REROLL, CUE_ATTUNE, CUE_GLYPH_STREAM, CUE_ECHO_FLARE, CUE_BLOOD_OFFER,
        CUE_RUNED_REFORGE, CUE_SOUL_RIFT, CUE_GLYPH_BURN,
        CUE_GLYPH_TRAIL, CUE_FEED, CUE_LAPIS_POP, CUE_XP_SWIRL, CUE_GRIND_GATHER,
        CUE_REBIND, CUE_SIPHON, CUE_INFUSION, CUE_SHATTER,
        CUE_GEAR_GLYPHS, CUE_THORN_BURST, CUE_RUNE_PULSE, CUE_RUNIC_NOVA, CUE_RUNE_STAGE, CUE_SHARD_GATHER)) {
      declarations.cue(id, CueSource.renderer());
    }
    for (Id id : List.of(CUE_SOUL_MARK, CUE_SOUL_SAVED, CUE_ATTUNE_COMMIT, CUE_ECHO_CHARGE, CUE_PAGE_SETTLE,
        CUE_SOULFORGED_SHED, CUE_SOULFORGED_AWAKE, CUE_HAND_WORK, CUE_GOLEM_INSCRIBE, CUE_ORB_BANK,
        CUE_COLLAR_BIND, CUE_ASCENDANT_DRAUGHT, CUE_COATED_STEEL, CUE_RUNED_SPLASH, CUE_HEX_LIFT, CUE_HEX_STRIKE, CUE_WARD_INSCRIBE, CUE_SEEK_BIND,
        CUE_SEEK_PULSE, CUE_RUNE_LINK, CUE_SHIELD_RUNES, CUE_SIPHON_BOOK, CUE_MACE_WEIGHT, CUE_GRAVITY_WELL, CUE_JOUST, CUE_JOUST_HIT, CUE_SEED_FORTUNE,
        CUE_KNUCKLE_INK, CUE_SHADOW_OFFER, CUE_RIFT_REND, CUE_RIFT_REND_LAND, CUE_PEARL_STRIKE, CUE_PEARL_STRIKE_HIT, CUE_OMNI_BIND,
        CUE_RUIN_OFFER, CUE_ENCHANT_SPARK, CUE_HIGH_ENCHANT, CUE_WARD_FLASH, CUE_WIDE_SCRIPT, CUE_SILKEN_ERASURE, CUE_SPELL_WARD, CUE_SIGIL_CIRCLE,
        CUE_ORE_FEED, CUE_CATCH_FEED, CUE_BRED_FEED, CUE_GOLEM_TOOLING, CUE_SIPHON_NOTCH, CUE_FIREPROOF_BOND,
        CUE_THORN_BINDING, CUE_THORNY_KNUCKLES, CUE_KNUCKLE_INK_HELD, CUE_KNUCKLE_INK_HIT, CUE_RUIN_ATTUNE, CUE_WINDCUT, CUE_WINDCUT_HIT, CUE_UPDRAFT_EDGE,
        CUE_UPDRAFT_REFUND, CUE_BLUR_WARD, CUE_SUNDER_RUNE, CUE_RUNIC_HURL, CUE_RING_COUNT)) {
      declarations.cue(id, CueSource.renderer());
    }
    for (Id id : List.of(CUE_STASIS_SCRIPT, CUE_STASIS_SCRIPT_PULSE, CUE_REPLAYED_RUNES, CUE_REPLAYED_RUNES_HIT,
        CUE_REPLAYED_RUNES_REFUND, CUE_QUICKENED_EDGE)) {
      declarations.cue(id, CueSource.renderer());
    }
    declarations.component(SOUL_LINK);
    declarations.component(ECHO_CHARGE);
    declarations.component(ASCENSION);
    declarations.component(TROPHY_BANE);
    declarations.component(FORTUNE_SEED);
    declarations.component(SEEKING);
    declarations.component(RELIC);
    declarations.component(BOUND_TOOLS);
    for (Binding binding : List.of(TOME_SPLIT, HAND_SPLIT)) {
      declarations.binding(binding);
    }
    declarations.palette(new SkillPalette(SKILL, List.of(
        swap("enchant", "glyph"),
        swap("end_rod", "rune_line"),
        swap("crit", "glyph"),
        swap("portal", "glyph"),
        swap("reverse_portal", "glyph"),
        swap("witch", "rune_line"),
        swap("dust", "lapis_mote"),
        swap("totem_of_undying", "xp_glint"),
        swap("happy_villager", "xp_glint"),
        swap("glow", "rune_line"),
        swap("flash", "glyph"))));
  }

  private static SkillPalette.Swap swap(String vanilla, String particle) {
    return new SkillPalette.Swap(Id.minecraft(vanilla), Id.adapt(particle), null);
  }

  private static Id cue(String name) {
    return Id.adapt("enchanting/" + name);
  }

  private static Id layer(String name) {
    return Id.adapt("enchanting/" + name);
  }

  private static Binding bind(Id id, VanillaAction action, Id... owners) {
    Binding.Builder builder = Binding.builder(id, action).category(SKILL);
    for (Id owner : owners) {
      builder.owner(owner);
    }
    return builder.build();
  }
}
