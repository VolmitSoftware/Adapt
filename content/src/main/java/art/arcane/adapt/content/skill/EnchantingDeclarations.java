package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.mutation.signature.RunedReforge;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.GrindstoneDash;
import art.arcane.adapt.content.declare.AdaptIds;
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
  public static final Id CUE_SPRING_DASH = GrindstoneDash.CUE;
  public static final Id CUE_SPRING_PIPS = cue("spring_pips");
  public static final Id CUE_RUNED_REFORGE = cue("runed_reforge");
  public static final Id CUE_SOUL_RIFT = cue("soul_rift");
  public static final Id CUE_GLYPH_BURN = cue("glyph_burn");
  public static final Id CUE_PAGE_FLARE = cue("page_flare");
  public static final Id CUE_GLYPH_TRAIL = cue("glyph_trail");
  public static final Id CUE_FEED = cue("feed");
  public static final Id CUE_LAPIS_POP = cue("lapis_pop");
  public static final Id CUE_XP_SWIRL = cue("xp_swirl");
  public static final Id CUE_GRIND_GATHER = cue("grind_gather");
  public static final Id CUE_REBIND = cue("rebind");
  public static final Id CUE_SIPHON = cue("siphon");
  public static final Id CUE_INFUSION = cue("infusion");
  public static final Id CUE_AGED_TICK = cue("aged_tick");
  public static final Id CUE_SHATTER = cue("shatter");
  public static final Id CUE_FEATHER_LAND = cue("feather_land");
  public static final Id CUE_CHAIN_SHIMMER = cue("chain_shimmer");
  public static final Id CUE_GEAR_GLYPHS = cue("gear_glyphs");
  public static final Id CUE_THORN_BURST = cue("thorn_burst");
  public static final Id CUE_RUNE_PULSE = cue("rune_pulse");
  public static final Id CUE_RUNE_STAGE = cue("rune_stage");
  public static final Id CUE_SHARD_GATHER = cue("shard_gather");
  public static final Id CUE_ORB_GLOW = cue("orb_glow");
  public static final Id CUE_SOUL_MARK = cue("soul_mark");
  public static final Id CUE_SOUL_SAVED = cue("soul_saved");
  public static final Id CUE_ATTUNE_COMMIT = cue("attune_commit");
  public static final Id CUE_ECHO_CHARGE = cue("echo_charge");
  public static final Id CUE_PAGE_SETTLE = cue("page_settle");
  public static final Id CUE_SOULFORGED_SHED = cue("soulforged_shed");
  public static final Id CUE_SOULFORGED_AWAKE = cue("soulforged_awake");
  public static final Id CUE_HAND_WORK = cue("hand_work");
  public static final Id CUE_GOLEM_INSCRIBE = cue("golem_inscribe");
  public static final Id CUE_LIFT_LINK = cue("lift_link");
  public static final Id CUE_ORB_BANK = cue("orb_bank");
  public static final Id CUE_COLLAR_BIND = cue("collar_bind");
  public static final Id CUE_STEEP_SOAK = cue("steep_soak");
  public static final Id CUE_HEX_LIFT = cue("hex_lift");
  public static final Id CUE_HEX_STRIKE = cue("hex_strike");
  public static final Id CUE_WARD_INSCRIBE = cue("ward_inscribe");
  public static final Id CUE_SEEK_BIND = cue("seek_bind");
  public static final Id CUE_SEEK_PULSE = cue("seek_pulse");
  public static final Id CUE_CURSE_SINK = cue("curse_sink");
  public static final Id CUE_SHIELD_RUNES = cue("shield_runes");
  public static final Id CUE_SIPHON_BOOK = cue("siphon_book");
  public static final Id CUE_MACE_WEIGHT = cue("mace_weight");
  public static final Id CUE_SEED_FORTUNE = cue("seed_fortune");
  public static final Id CUE_KNUCKLE_INK = cue("knuckle_ink");
  public static final Id CUE_SPRINT_STAMP = cue("sprint_stamp");
  public static final Id CUE_SHADOW_OFFER = cue("shadow_offer");
  public static final Id CUE_PEARL_INK = cue("pearl_ink");
  public static final Id CUE_OMNI_BIND = cue("omni_bind");
  public static final Id CUE_SPRING_BANK = cue("spring_bank");
  public static final Id CUE_RUIN_OFFER = cue("ruin_offer");
  public static final Id CUE_ENCHANT_SPARK = cue("enchant_spark");
  public static final Id CUE_HIGH_ENCHANT = cue("high_enchant");

  public static final Id LAYER_HEX_FIST = LayerLook.declare(layer("hex_fist"), LayerLook.aura(0x3F5FE0));

  public static final String MARK_CHANNEL_RUNE_READER = "enchanting-rune-reader";
  public static final String MARK_CHANNEL_WARDS = "enchanting-wards";
  public static final String MARK_CHANNEL_SWIFT_LIFT = "enchanting-swift-lift";
  public static final String MARK_CHANNEL_FORTUNE = "enchanting-fortune-seeds";

  public static final Id KERNEL_GRINDSTONE_SPRING = Id.adapt("enchanting/grindstone_spring");
  public static final Id BIND_GRINDSTONE_SPRING = GrindstoneDash.BINDING;
  public static final Binding GRINDSTONE_SPRING = bind(BIND_GRINDSTONE_SPRING, VanillaAction.ATTACK,
      BindingOwners.pair("enchanting", "agility", AbilitySlot.SECOND));
  public static final Binding REROLL = bind(Id.adapt("enchanting/reroll"), VanillaAction.USE,
      Id.adapt("enchanting/offer_reroll"), Id.adapt("enchanting/upgrade/fate_weaver"));
  public static final Binding SOUL_LINK_ITEM = bind(Id.adapt("enchanting/soul_link"), VanillaAction.USE,
      Id.adapt("enchanting/soul_link"), Id.adapt("enchanting/upgrade/soulforged"));
  public static final Binding ASCEND = bind(Id.adapt("enchanting/ascend"), VanillaAction.ATTACK,
      Id.adapt("enchanting/upgrade/soulforged"));
  public static final Binding TOME_SPLIT = bind(Id.adapt("enchanting/tome_split"), VanillaAction.DROP,
      Id.adapt("enchanting/tome_rebinding"));
  public static final Binding HAND_SPLIT = bind(Id.adapt("enchanting/hand_split"), VanillaAction.DROP,
      Id.adapt("enchanting/upgrade/arcane_hand"));
  public static final Binding FATE_GLIMPSE = bind(Id.adapt("enchanting/fate_glimpse"), VanillaAction.USE,
      BindingOwners.pair("enchanting", "chronos", AbilitySlot.SECOND));
  public static final Binding KNUCKLE_SCRIPT = bind(Id.adapt("enchanting/knuckle_script"), VanillaAction.USE,
      BindingOwners.pair("enchanting", "unarmed", AbilitySlot.FIRST));

  public static final ItemComponent.Definition<String> SOUL_LINK =
      ItemComponent.of(AdaptIds.Components.SOUL_LINK, DataCodecs.STRING);
  public static final ItemComponent.Definition<int[]> ECHO_CHARGE =
      ItemComponent.of(Id.adapt("echo_charge"), DataCodecs.INT_ARRAY);
  public static final ItemComponent.Definition<String> ASCENSION =
      ItemComponent.of(Id.adapt("ascension"), DataCodecs.STRING);
  public static final ItemComponent.Definition<String> TROPHY_BANE =
      ItemComponent.of(Id.adapt("trophy_bane"), DataCodecs.STRING);
  public static final ItemComponent.Definition<String> STEEPED =
      ItemComponent.of(Id.adapt("steeped"), DataCodecs.STRING);
  public static final ItemComponent.Definition<String> SEEKING =
      ItemComponent.of(Id.adapt("seeking"), DataCodecs.STRING);
  public static final ItemComponent.Definition<String> BOUND_TOOLS =
      ItemComponent.of(Id.adapt("bound_tools"), DataCodecs.STRING);
  public static final ItemComponent.Definition<String> RELIC =
      ItemComponent.of(Id.adapt("relic"), DataCodecs.STRING);
  public static final ItemComponent.Definition<String> LANDING_STAMP =
      ItemComponent.of(Id.adapt("landing_stamp"), DataCodecs.STRING);
  public static final ItemComponent.Definition<String> FORTUNE_SEED =
      ItemComponent.of(Id.adapt("fortune_seed"), DataCodecs.STRING);

  private EnchantingDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.item(RunedReforge.RunedBook.ITEM);
    for (Id id : List.of(CUE_QUICK_ENCHANT, CUE_REROLL, CUE_ATTUNE, CUE_GLYPH_STREAM, CUE_ECHO_FLARE, CUE_BLOOD_OFFER,
        CUE_SPRING_DASH, CUE_SPRING_PIPS, CUE_RUNED_REFORGE, CUE_SOUL_RIFT, CUE_GLYPH_BURN,
        CUE_PAGE_FLARE, CUE_GLYPH_TRAIL, CUE_FEED, CUE_LAPIS_POP, CUE_XP_SWIRL, CUE_GRIND_GATHER,
        CUE_REBIND, CUE_SIPHON, CUE_INFUSION, CUE_AGED_TICK, CUE_SHATTER, CUE_FEATHER_LAND, CUE_CHAIN_SHIMMER,
        CUE_GEAR_GLYPHS, CUE_THORN_BURST, CUE_RUNE_PULSE, CUE_RUNE_STAGE, CUE_SHARD_GATHER, CUE_ORB_GLOW)) {
      declarations.cue(id, CueSource.renderer());
    }
    for (Id id : List.of(CUE_SOUL_MARK, CUE_SOUL_SAVED, CUE_ATTUNE_COMMIT, CUE_ECHO_CHARGE, CUE_PAGE_SETTLE,
        CUE_SOULFORGED_SHED, CUE_SOULFORGED_AWAKE, CUE_HAND_WORK, CUE_GOLEM_INSCRIBE, CUE_LIFT_LINK, CUE_ORB_BANK,
        CUE_COLLAR_BIND, CUE_STEEP_SOAK, CUE_HEX_LIFT, CUE_HEX_STRIKE, CUE_WARD_INSCRIBE, CUE_SEEK_BIND,
        CUE_SEEK_PULSE, CUE_CURSE_SINK, CUE_SHIELD_RUNES, CUE_SIPHON_BOOK, CUE_MACE_WEIGHT, CUE_SEED_FORTUNE,
        CUE_KNUCKLE_INK, CUE_SPRINT_STAMP, CUE_SHADOW_OFFER, CUE_PEARL_INK, CUE_OMNI_BIND, CUE_SPRING_BANK,
        CUE_RUIN_OFFER, CUE_ENCHANT_SPARK, CUE_HIGH_ENCHANT)) {
      declarations.cue(id, CueSource.renderer());
    }
    declarations.component(SOUL_LINK);
    declarations.component(ECHO_CHARGE);
    declarations.component(ASCENSION);
    declarations.component(TROPHY_BANE);
    declarations.component(STEEPED);
    declarations.component(FORTUNE_SEED);
    declarations.component(SEEKING);
    declarations.component(RELIC);
    declarations.component(BOUND_TOOLS);
    declarations.component(LANDING_STAMP);
    for (Binding binding : List.of(GRINDSTONE_SPRING, REROLL, SOUL_LINK_ITEM, ASCEND, TOME_SPLIT, HAND_SPLIT,
        FATE_GLIMPSE, KNUCKLE_SCRIPT)) {
      declarations.binding(binding);
    }
    declarations.motion(KERNEL_GRINDSTONE_SPRING, GrindstoneDash.kernel());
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
