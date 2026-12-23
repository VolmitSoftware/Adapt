package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.pairs.golemancy.PocketRiderKernel;
import art.arcane.adapt.content.mutation.pairs.golemancy.SpringboardKernel;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** What Golemancy declares: its kernels, cues, sounds, palette and registered things. */
public final class GolemancyDeclarations {
  public static final Id SKILL = Id.adapt("golemancy");

  public static final ParticleDefinition ANIMUS = new ParticleDefinition(Id.adapt("animus"), "golemancy_ribbon",
      ParticleDefinition.Motion.RIBBON, 24, 0.12F, 0.04F, ParticleDefinition.Tint.SKILL, true, Particles.END_ROD);
  public static final ParticleDefinition RUNE_GLYPH = new ParticleDefinition(Id.adapt("rune_glyph"), "golemancy_glyph",
      ParticleDefinition.Motion.ORBIT, 30, 0.15F, 0.12F, ParticleDefinition.Tint.CALLER, true, Particles.ENCHANT);
  public static final ParticleDefinition GEAR_SPARK = new ParticleDefinition(Id.adapt("gear_spark"), "golemancy_spark",
      ParticleDefinition.Motion.SPARK, 10, 0.08F, 0.02F, ParticleDefinition.Tint.SKILL, true, Particles.CRIT);
  public static final ParticleDefinition WARD_PLATE = new ParticleDefinition(Id.adapt("ward_plate"), "glyph",
      ParticleDefinition.Motion.DRIFT, 26, 0.15F, 0.12F, ParticleDefinition.Tint.CALLER, true, Particles.ENCHANT);
  public static final ParticleDefinition FROST_SPLINTER = new ParticleDefinition(Id.adapt("frost_splinter"), "frost_splinter",
      ParticleDefinition.Motion.SPARK, 14, 0.13F, 0.07F, ParticleDefinition.Tint.NONE, false, Particles.SNOWFLAKE);

  public static final Id CUE_BIND = cue("bind");
  public static final Id CUE_COLOSSUS = cue("colossus");
  public static final Id CUE_GUARD_STANCE = cue("guard_stance");
  public static final Id CUE_HARVEST = cue("harvest");
  public static final Id CUE_MEND = cue("mend");
  public static final Id CUE_COMMAND = cue("command");
  public static final Id CUE_STASIS = cue("stasis");
  public static final Id CUE_FROST_SHARD = cue("frost_shard");
  public static final Id CUE_SHIELD_FLASH = cue("shield_flash");
  public static final Id CUE_BELL = cue("bell");
  public static final Id CUE_VOID_RIPPLE = cue("void_ripple");
  public static final Id CUE_SINK = cue("sink");
  public static final Id CUE_SHADOW_STEP = cue("shadow_step");
  public static final Id CUE_THREAD = cue("thread");
  public static final Id CUE_SQUASH = cue("squash");
  public static final Id CUE_PAGE_FOLD = cue("page_fold");
  public static final Id CUE_BONE_LEGION = cue("bone_legion");
  public static final Id CUE_KENNEL = cue("kennel");
  public static final Id CUE_CHOP = cue("chop");
  public static final Id CUE_FROST_SHATTER = cue("frost_shatter");

  public static final Id CUE_TETHER = cue("tether");
  public static final Id CUE_ANIMUS_CRACK = cue("animus_crack");
  public static final Id CUE_SPARK_TRAIL = cue("spark_trail");
  public static final Id CUE_WHET = cue("whet");
  public static final Id CUE_SCRAP_HANDS = cue("scrap_hands");
  public static final Id CUE_ASSEMBLY_GOLEM = cue("assembly_golem");
  public static final Id CUE_POWDER_GALLERY = cue("powder_gallery");
  public static final Id CUE_LIVING_LEDGE = cue("living_ledge");
  public static final Id CUE_POUNCE_ORDER = cue("pounce_order");
  public static final Id CUE_FEINT_REPLY = cue("feint_reply");
  public static final Id CUE_TROPHY_GLINT = cue("trophy_glint");
  public static final Id CUE_BLADE_TRAIL = cue("blade_trail");
  public static final Id CUE_HEAVY_CRIT = cue("heavy_crit");
  public static final Id CUE_BUILDER_GOLEM = cue("builder_golem");
  public static final Id CUE_MASONS_WATCH = cue("masons_watch");
  public static final Id CUE_SIEGE_LADDER = cue("siege_ladder");
  public static final Id CUE_FELLING_CREW = cue("felling_crew");
  public static final Id CUE_RELAY_THROW = cue("relay_throw");
  public static final Id CUE_BREWMASTER = cue("brewmaster");
  public static final Id CUE_CENSER_WALK = cue("censer_walk");
  /** The cues the Golemancy pair abilities play. */
  public static final List<Id> PAIR_CUES = List.of(CUE_TETHER, CUE_ANIMUS_CRACK, CUE_SPARK_TRAIL, CUE_WHET, CUE_SCRAP_HANDS, CUE_LIVING_LEDGE,
      CUE_POUNCE_ORDER, CUE_FEINT_REPLY, CUE_TROPHY_GLINT, CUE_BLADE_TRAIL, CUE_HEAVY_CRIT, cue("pin_snow"), CUE_CENSER_WALK, CUE_BREWMASTER, cue("node_place"),
      CUE_BUILDER_GOLEM, CUE_MASONS_WATCH, CUE_SIEGE_LADDER, CUE_FELLING_CREW, CUE_RELAY_THROW,
      CUE_ASSEMBLY_GOLEM, CUE_POWDER_GALLERY);
  public static final Id CUE_BOUND = cue("bound");
  public static final Id CUE_BIND_FIZZLE = cue("bind_fizzle");
  public static final Id CUE_REBORN = cue("reborn");
  public static final Id CUE_CORE_CRUMBLE = cue("core_crumble");
  public static final Id CUE_SHATTER = cue("shatter");
  public static final Id CUE_PACK_CHANNEL = cue("pack_channel");
  public static final Id CUE_ANGLER = cue("angler");
  public static final Id CUE_BREAK_WORK = cue("break_work");
  public static final Id CUE_RANCHER_HEARTS = cue("rancher_hearts");
  public static final Id CUE_FULL = cue("full");
  public static final Id CUE_BUILT = cue("built");
  public static final Id CUE_REPAIR = cue("repair");
  public static final Id CUE_PLINTH = cue("plinth");
  public static final Id CUE_INFUSION_SWIRL = cue("infusion_swirl");
  public static final Id CUE_INFUSION_BURST = cue("infusion_burst");
  public static final Id CUE_INFUSION_FIZZLE = cue("infusion_fizzle");
  public static final Id CUE_BRAWLER_HURL = cue("brawler_hurl");
  public static final Id CUE_BREW_RUNE = cue("brew_rune");
  public static final Id CUE_TOWER_SHIELD = cue("tower_shield");
  public static final Id CUE_RIPOSTE_STRIKE = cue("riposte_strike");
  public static final Id CUE_SPRINGBOARD = cue("springboard");
  public static final Id CUE_MOSS_MEND = cue("moss_mend");
  public static final Id CUE_OPENING_BELL = cue("opening_bell");
  public static final Id CUE_SHIELD_TOSS = cue("shield_toss");
  public static final Id CUE_SENTRY_AMBUSH = cue("sentry_ambush");
  public static final Id CUE_KENNEL_FREEZE = cue("kennel_freeze");
  public static final Id CUE_KENNEL_WAKE = cue("kennel_wake");
  public static final Id CUE_TEMPER = cue("temper");
  public static final Id CUE_GOLEM_CLEAVE = cue("golem_cleave");
  public static final Id CUE_GOLEM_SUNDER = cue("golem_sunder");
  public static final Id CUE_GOLEM_CLAP = cue("golem_clap");
  public static final Id CUE_MASTERWORK_SET = cue("masterwork_set");
  public static final Id CUE_CORE_SET = cue("core_set");
  public static final Id CUE_SENTRY_HIDE = cue("sentry_hide");
  public static final Id CUE_COPPER_OVERDRIVE = cue("copper_overdrive");
  public static final Id CUE_COPPER_ARC = cue("copper_arc");
  public static final Id CUE_LAST_STAND = cue("last_stand");
  public static final Id CUE_LAST_STAND_HOLD = cue("last_stand_hold");
  public static final Id CUE_BASTION_BRACE = cue("bastion_brace");
  public static final Id CUE_BASTION_PLANT = cue("bastion_plant");
  public static final Id CUE_BASTION_BASH = cue("bastion_bash");
  public static final Id CUE_MAGNET_PULL = cue("magnet_pull");
  public static final Id CUE_WADE_PULL = cue("wade_pull");
  public static final Id CUE_FRAME_VENT = cue("frame_vent");
  public static final Id CUE_TICK_KEEPER = cue("tick_keeper");
  public static final Id CUE_STILL_SENTRY = cue("still_sentry");
  public static final Id CUE_IRON_DEBT = cue("iron_debt");
  public static final Id CUE_PATHFINDER = cue("pathfinder");
  public static final Id CUE_HOARDED_GRIT = cue("hoarded_grit");
  public static final Id CUE_WATCHFUL_FRAMES = cue("watchful_frames");
  public static final Id CUE_LARDER_LINK = cue("larder_link");
  public static final Id CUE_REAPING_FRAMES = cue("reaping_frames");
  /** The cues for Golemancy's secondary beats: hits, procs, rituals and work feedback. */
  public static final List<Id> HIT_CUES = List.of(CUE_BOUND, CUE_BIND_FIZZLE, CUE_REBORN, CUE_CORE_CRUMBLE, CUE_SHATTER,
      CUE_PACK_CHANNEL, CUE_ANGLER, CUE_BREAK_WORK, CUE_RANCHER_HEARTS, CUE_FULL, CUE_BUILT, CUE_REPAIR,
      CUE_PLINTH, CUE_INFUSION_SWIRL, CUE_INFUSION_BURST, CUE_INFUSION_FIZZLE, CUE_BRAWLER_HURL, CUE_BREW_RUNE,
      CUE_TOWER_SHIELD, CUE_RIPOSTE_STRIKE, CUE_SPRINGBOARD, CUE_MOSS_MEND, CUE_OPENING_BELL,
      CUE_SHIELD_TOSS, CUE_SENTRY_AMBUSH, CUE_KENNEL_FREEZE, CUE_KENNEL_WAKE, CUE_TEMPER,
      CUE_GOLEM_CLEAVE, CUE_GOLEM_SUNDER, CUE_GOLEM_CLAP, CUE_MASTERWORK_SET, CUE_CORE_SET, CUE_SENTRY_HIDE,
      CUE_COPPER_OVERDRIVE, CUE_COPPER_ARC, CUE_LAST_STAND, CUE_LAST_STAND_HOLD, CUE_BASTION_BRACE, CUE_BASTION_PLANT,
      CUE_BASTION_BASH,
      CUE_MAGNET_PULL, CUE_WADE_PULL, CUE_FRAME_VENT, CUE_TICK_KEEPER, CUE_STILL_SENTRY, CUE_IRON_DEBT,
      CUE_PATHFINDER, CUE_HOARDED_GRIT, CUE_WATCHFUL_FRAMES, CUE_LARDER_LINK, CUE_REAPING_FRAMES);

  public static final Id LAYER_PACK = LayerLook.declare(layer("pack"), LayerLook.item(LayerLook.Anchor.BACK));
  public static final Id LAYER_CARRIED = LayerLook.declare(layer("carried"), LayerLook.item(LayerLook.Anchor.CHEST));
  public static final Id LAYER_RUNES = LayerLook.declare(layer("runes"), LayerLook.NONE);
  public static final Id LAYER_FILIGREE = LayerLook.declare(layer("filigree"),
      LayerLook.inset(LayerLook.Anchor.CHEST, Id.adapt("fx/golem_filigree"), 0xFFFFFFFF));
  public static final Id LAYER_PATCH = LayerLook.declare(layer("patch"), LayerLook.item(LayerLook.Anchor.CHEST));
  public static final Id LAYER_FROST = LayerLook.declare(layer("frost"), LayerLook.tint(Id.minecraft("packed_ice"), 0xB0C8E8FF));
  public static final Id LAYER_STONE_PLATES = LayerLook.declare(layer("stone_plates"), LayerLook.tint(Id.minecraft("stone"), 0xCCB0B0B0).withCount());
  public static final Id LAYER_CORE_GLOW = LayerLook.declare(layer("core_glow"), LayerLook.NONE);
  /** Two core gems high on the chest, in the filigree's sockets when the golem wears one. */
  public static final Id LAYER_TWIN_CORES = LayerLook.declare(layer("twin_cores"),
      LayerLook.inset(LayerLook.Anchor.CHEST, Id.adapt("fx/golem_twin_cores"), 0xFFFFFFFF));
  public static final Id LAYER_FISHING_LINE = LayerLook.declare(layer("fishing_line"), LayerLook.item(LayerLook.Anchor.HAND));
  public static final Id LAYER_GHOSTED = LayerLook.declare(layer("ghosted"), LayerLook.NONE);
  public static final Id LAYER_SEAT = LayerLook.declare(layer("seat"), LayerLook.item(LayerLook.Anchor.BACK));

  public static final Id KERNEL_SPRINGBOARD = Id.adapt("golemancy/springboard");
  public static final Id KERNEL_POCKET_RIDER = Id.adapt("golemancy/pocket_steer");

  /** States: {@code type} is the node type ordinal, {@code face} the face it sits on, {@code channel} 0 or a dye plus one. */
  public static final CustomBlock.Definition<CustomBlock.Plain> WORK_NODE = CustomBlock.builder(AdaptIds.Blocks.WORK_NODE,
          Id.minecraft("stone_button"))
      .faceAttached()
      .noCollision()
      .noItem()
      .unbreakableByOthers()
      .light(4)
      .state("type", 10)
      .state("face", 6)
      .state("channel", 17)
      .build();
  public static final CustomBlock.Definition<CustomBlock.Plain> PLINTH = CustomBlock.builder(AdaptIds.Blocks.PLINTH,
          Id.minecraft("lodestone"))
      .unbreakableByOthers()
      .light(6)
      .state("infusing", 2)
      .build();
  public static final CustomBlock.Definition<CustomBlock.Plain> PEDESTAL = CustomBlock.builder(AdaptIds.Blocks.PEDESTAL,
          Id.minecraft("cut_copper"))
      .unbreakableByOthers()
      .build();
  public static final CustomBlock.Definition<CustomBlock.Plain> DORMANT_SNOW = statue(AdaptIds.Blocks.DORMANT_GOLEM_SNOW, "snow_block");
  public static final CustomBlock.Definition<CustomBlock.Plain> DORMANT_IRON = statue(AdaptIds.Blocks.DORMANT_GOLEM_IRON, "iron_block");
  public static final CustomBlock.Definition<CustomBlock.Plain> DORMANT_BONE = statue(AdaptIds.Blocks.DORMANT_GOLEM_BONE, "bone_block");
  public static final CustomBlock.Definition<CustomBlock.Plain> DORMANT_COPPER = statue(AdaptIds.Blocks.DORMANT_GOLEM_COPPER, "copper_block");

  private GolemancyDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.particle(ANIMUS);
    declarations.particle(RUNE_GLYPH);
    declarations.particle(GEAR_SPARK);
    declarations.particle(FROST_SPLINTER);
    declarations.particle(WARD_PLATE);
    declarations.palette(new SkillPalette(SKILL, List.of(
        swap(Particles.END_ROD, ANIMUS.spec()),
        swap(Particles.WAX_ON, ANIMUS.spec()),
        swap(Particles.REVERSE_PORTAL, ANIMUS.spec()),
        swap(Particles.ENCHANT, RUNE_GLYPH.spec()),
        swap(Particles.WITCH, RUNE_GLYPH.spec()),
        swap(Particles.CRIT, GEAR_SPARK.spec()),
        swap(Particles.ELECTRIC_SPARK, GEAR_SPARK.spec())
    )));
    for (CustomBlock.Definition<CustomBlock.Plain> block : List.of(WORK_NODE, PLINTH, PEDESTAL, DORMANT_SNOW, DORMANT_IRON,
        DORMANT_BONE, DORMANT_COPPER)) {
      declarations.block(block);
    }
    for (CustomItem.Definition<CustomItem.Plain> item : GolemItems.items()) {
      declarations.item(item);
    }
    declarations.motion(KERNEL_SPRINGBOARD, new SpringboardKernel());
    declarations.motion(KERNEL_POCKET_RIDER, MotionAbility.mounted(new PocketRiderKernel()));
    for (Id data : List.of(CUE_BIND, CUE_COLOSSUS, CUE_GUARD_STANCE, CUE_HARVEST, CUE_MEND, CUE_COMMAND, CUE_STASIS,
        CUE_FROST_SHARD, CUE_SHIELD_FLASH, CUE_BELL, CUE_VOID_RIPPLE, CUE_SINK,
        CUE_SHADOW_STEP, CUE_THREAD, CUE_SQUASH, CUE_PAGE_FOLD, CUE_BONE_LEGION, CUE_KENNEL, CUE_CHOP, CUE_FROST_SHATTER)) {
      declarations.cue(data, CueSource.renderer());
    }
    for (Id data : PAIR_CUES) {
      declarations.cue(data, CueSource.renderer());
    }
    for (Id data : HIT_CUES) {
      declarations.cue(data, CueSource.renderer());
    }
  }

  /** The statue block of a dormant golem's body, or null for a block that is none. */
  public static @Nullable CustomBlock.Definition<CustomBlock.Plain> statueOf(Id dormantBlock) {
    String path = dormantBlock.path();
    if (path.contains("snow")) {
      return DORMANT_SNOW;
    }
    if (path.contains("bone")) {
      return DORMANT_BONE;
    }
    if (path.contains("copper")) {
      return DORMANT_COPPER;
    }
    return path.contains("iron") ? DORMANT_IRON : null;
  }

  private static CustomBlock.Definition<CustomBlock.Plain> statue(Id id, String fallback) {
    return CustomBlock.builder(id, Id.minecraft(fallback)).state("facing", 4).build();
  }

  private static Id cue(String name) {
    return Id.adapt("golemancy/" + name);
  }

  private static Id layer(String name) {
    return Id.adapt("golemancy/" + name);
  }

  private static SkillPalette.Swap swap(ParticleSpec vanilla, ParticleSpec particle) {
    return new SkillPalette.Swap(vanilla.type(), particle.type(), (Rgb) null);
  }
}
