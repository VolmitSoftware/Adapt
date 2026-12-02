package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.pairs.golemancy.PocketRiderKernel;
import art.arcane.adapt.content.mutation.pairs.golemancy.SpringboardKernel;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** What Golemancy declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class GolemancyDeclarations {
  public static final Id SKILL = Id.adapt("golemancy");

  public static final ParticleDefinition ANIMUS = new ParticleDefinition(Id.adapt("animus"), "golemancy_ribbon",
      ParticleDefinition.Motion.RIBBON, 24, 0.12F, 0.04F, ParticleDefinition.Tint.SKILL, true, Particles.END_ROD);
  public static final ParticleDefinition RUNE_GLYPH = new ParticleDefinition(Id.adapt("rune_glyph"), "golemancy_glyph",
      ParticleDefinition.Motion.ORBIT, 30, 0.16F, 0.12F, ParticleDefinition.Tint.CALLER, true, Particles.ENCHANT);
  public static final ParticleDefinition GEAR_SPARK = new ParticleDefinition(Id.adapt("gear_spark"), "golemancy_spark",
      ParticleDefinition.Motion.SPARK, 10, 0.08F, 0.02F, ParticleDefinition.Tint.SKILL, true, Particles.CRIT);

  public static final Id CUE_BIND = cue("bind");
  public static final Id CUE_COLOSSUS = cue("colossus");
  public static final Id CUE_GUARD_STANCE = cue("guard_stance");
  public static final Id CUE_WORK = cue("work");
  public static final Id CUE_MEND = cue("mend");
  public static final Id CUE_COMMAND = cue("command");
  public static final Id CUE_STASIS = cue("stasis");
  public static final Id CUE_WAKE = cue("wake");
  public static final Id CUE_INFUSION = cue("infusion");
  public static final Id CUE_FROST_SHARD = cue("frost_shard");
  public static final Id CUE_MASTERWORK = cue("masterwork");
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
  public static final Id CUE_SCRAP = cue("scrap");
  public static final Id CUE_SKID = cue("skid");
  public static final Id CUE_TROPHY_GLINT = cue("trophy_glint");
  public static final Id CUE_BLADE_TRAIL = cue("blade_trail");
  public static final Id CUE_HEAVY_CRIT = cue("heavy_crit");
  public static final Id CUE_STONE_DRAW = cue("stone_draw");
  /** The cues the Golemancy pair abilities play. */
  public static final List<Id> PAIR_CUES = List.of(CUE_TETHER, CUE_ANIMUS_CRACK, CUE_SPARK_TRAIL, CUE_WHET, CUE_SCRAP, CUE_SKID,
      CUE_TROPHY_GLINT, CUE_BLADE_TRAIL, CUE_HEAVY_CRIT, CUE_STONE_DRAW, cue("pin_snow"), cue("medic"), cue("node_place"));
  public static final Id CUE_BOUND = cue("bound");
  public static final Id CUE_BIND_FIZZLE = cue("bind_fizzle");
  public static final Id CUE_REBORN = cue("reborn");
  public static final Id CUE_CORE_CRUMBLE = cue("core_crumble");
  public static final Id CUE_SHATTER = cue("shatter");
  public static final Id CUE_PACK_CHANNEL = cue("pack_channel");
  public static final Id CUE_RISE = cue("rise");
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
  public static final Id CUE_CLIMB_CATCH = cue("climb_catch");
  public static final Id CUE_FORMATION_BLOCK = cue("formation_block");
  public static final Id CUE_RIPOSTE_STRIKE = cue("riposte_strike");
  public static final Id CUE_SPRINGBOARD = cue("springboard");
  public static final Id CUE_MOSS_MEND = cue("moss_mend");
  public static final Id CUE_OPENING_BELL = cue("opening_bell");
  public static final Id CUE_SHIELD_TOSS = cue("shield_toss");
  public static final Id CUE_SIDESTEP = cue("sidestep");
  public static final Id CUE_SENTRY_AMBUSH = cue("sentry_ambush");
  public static final Id CUE_KENNEL_FREEZE = cue("kennel_freeze");
  public static final Id CUE_KENNEL_WAKE = cue("kennel_wake");
  public static final Id CUE_TEMPER = cue("temper");
  public static final Id CUE_AXE_THROW = cue("axe_throw");
  /** The cues for Golemancy's secondary beats: hits, procs, rituals and work feedback. */
  public static final List<Id> HIT_CUES = List.of(CUE_BOUND, CUE_BIND_FIZZLE, CUE_REBORN, CUE_CORE_CRUMBLE, CUE_SHATTER,
      CUE_PACK_CHANNEL, CUE_RISE, CUE_ANGLER, CUE_BREAK_WORK, CUE_RANCHER_HEARTS, CUE_FULL, CUE_BUILT, CUE_REPAIR,
      CUE_PLINTH, CUE_INFUSION_SWIRL, CUE_INFUSION_BURST, CUE_INFUSION_FIZZLE, CUE_BRAWLER_HURL, CUE_BREW_RUNE,
      CUE_CLIMB_CATCH, CUE_FORMATION_BLOCK, CUE_RIPOSTE_STRIKE, CUE_SPRINGBOARD, CUE_MOSS_MEND, CUE_OPENING_BELL,
      CUE_SHIELD_TOSS, CUE_SIDESTEP, CUE_SENTRY_AMBUSH, CUE_KENNEL_FREEZE, CUE_KENNEL_WAKE, CUE_TEMPER, CUE_AXE_THROW);

  public static final Id LAYER_OVERDRIVE = LayerLook.declare(layer("overdrive"), LayerLook.aura(0xFF7A2A));
  public static final Id LAYER_PACK = LayerLook.declare(layer("pack"), LayerLook.item(LayerLook.Anchor.BACK));
  public static final Id LAYER_CARRIED = LayerLook.declare(layer("carried"), LayerLook.item(LayerLook.Anchor.CHEST));
  public static final Id LAYER_RUNES = LayerLook.declare(layer("runes"), LayerLook.aura(0x3F5FE0));
  public static final Id LAYER_FILIGREE = LayerLook.declare(layer("filigree"), LayerLook.aura(0xC9A8FF));
  public static final Id LAYER_PATCH = LayerLook.declare(layer("patch"), LayerLook.item(LayerLook.Anchor.CHEST));
  public static final Id LAYER_FROST = LayerLook.declare(layer("frost"), LayerLook.tint(Id.minecraft("packed_ice"), 0xB0C8E8FF));
  public static final Id LAYER_STONE_PLATES = LayerLook.declare(layer("stone_plates"), LayerLook.tint(Id.minecraft("stone"), 0xCCB0B0B0).withCount());
  public static final Id LAYER_CORE_GLOW = LayerLook.declare(layer("core_glow"), LayerLook.aura(0x7FFFD4));
  public static final Id LAYER_SWEEP = LayerLook.declare(layer("sweep"), LayerLook.aura(0x9FE8FF));
  public static final Id LAYER_SUNDER = LayerLook.declare(layer("sunder"), LayerLook.crack(LayerLook.Anchor.CHEST));
  public static final Id LAYER_FISHING_LINE = LayerLook.declare(layer("fishing_line"), LayerLook.item(LayerLook.Anchor.HAND));
  public static final Id LAYER_GHOSTED = LayerLook.declare(layer("ghosted"), LayerLook.aura(0xFFFFFF));
  public static final Id LAYER_SEAT = LayerLook.declare(layer("seat"), LayerLook.item(LayerLook.Anchor.BACK));

  public static final Id KERNEL_SPRINGBOARD = Id.adapt("golemancy/springboard");
  public static final Id KERNEL_POCKET_RIDER = Id.adapt("golemancy/pocket_steer");

  public static final Binding ANIMUS_BINDING = bind("animus_binding", VanillaAction.USE,
      Id.adapt("golem/animus_binding"));
  public static final Binding OVERSEER_SIGNAL = bind("overseer_signal", VanillaAction.ATTACK,
      Id.adapt("golem/overseer"));
  public static final Binding OVERSEER_CYCLE = bind("overseer_cycle", VanillaAction.ATTACK, Id.adapt("golem/overseer"));
  public static final Binding ROSTER = bind("roster", VanillaAction.USE, Id.adapt("golem/overseer"));
  public static final Binding NODE_WEAVING = bind("node_weaving", VanillaAction.USE, Id.adapt("golem/node_weaving"));
  public static final Binding REBUILD = bind("rebuild", VanillaAction.USE, Id.adapt("golem/mending"));
  public static final Binding DEMOLITION = bind("demolition", VanillaAction.USE, BindingOwners.pair("golemancy", "architect", AbilitySlot.SECOND));
  public static final Binding BREWED_RUNE = bind("brewed_rune", VanillaAction.USE, BindingOwners.pair("golemancy", "brewing", AbilitySlot.THIRD));
  public static final Binding BOOKBOUND_RUNES = bind("bookbound_runes", VanillaAction.USE,
      BindingOwners.pair("golemancy", "enchanting", AbilitySlot.SECOND));
  public static final Binding POCKET_RIDER = bind("pocket_rider", VanillaAction.JUMP,
      BindingOwners.pair("golemancy", "kinetics", AbilitySlot.THIRD));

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
    for (Binding binding : List.of(ANIMUS_BINDING, OVERSEER_SIGNAL, OVERSEER_CYCLE, ROSTER, NODE_WEAVING, REBUILD,
        DEMOLITION, BREWED_RUNE, BOOKBOUND_RUNES, POCKET_RIDER)) {
      declarations.binding(binding);
    }
    declarations.motion(KERNEL_SPRINGBOARD, new SpringboardKernel());
    declarations.motion(KERNEL_POCKET_RIDER, MotionAbility.mounted(new PocketRiderKernel(POCKET_RIDER.id())));
    for (Id data : List.of(CUE_BIND, CUE_COLOSSUS, CUE_GUARD_STANCE, CUE_WORK, CUE_MEND, CUE_COMMAND, CUE_STASIS, CUE_WAKE,
        CUE_INFUSION, CUE_FROST_SHARD, CUE_MASTERWORK, CUE_SHIELD_FLASH, CUE_BELL, CUE_VOID_RIPPLE, CUE_SINK,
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

  private static Binding bind(String name, VanillaAction action, Id... owners) {
    Binding.Builder builder = Binding.builder(Id.adapt("golemancy/" + name), action).category(SKILL);
    for (Id owner : owners) {
      builder.owner(owner);
    }
    return builder.build();
  }
}
