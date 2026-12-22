package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.content.adaptation.nether.NetherKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** What Nether declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class NetherDeclarations {
  /** Cues drawn by coded renderers on the client instead of from cue data. */
  private static final Set<Id> CODED = new LinkedHashSet<>();
  public static final Id SKILL = Id.adapt("nether");

  /** Cues, as {@code adapt:nether/<name>}. */
  public static final class Cues {
    public static final Id SKULL = id("skull");
    public static final Id WITHER_WARD = coded("wither_ward");
    public static final Id SOUL_SHELL = coded("soul_shell");
    public static final Id SOUL_HARVEST = coded("soul_harvest");
    public static final Id SOUL_TO_GAUGE = coded("soul_to_gauge");
    public static final Id SOUL_CRACK = coded("soul_crack");
    public static final Id WITHER_TIP = coded("wither_tip");
    public static final Id BARTER_TOSS = coded("barter_toss");
    public static final Id BROKER_BONUS = coded("broker_bonus");
    public static final Id BARTER_DOUBLE = coded("barter_double");
    public static final Id FIREBRAND_QUARRY = coded("firebrand_quarry");
    public static final Id BURNING_DRAUGHT = coded("burning_draught");
    public static final Id FIRE_FIZZLE = coded("fire_fizzle");
    public static final Id FIRE_SNUFFED = coded("fire_snuffed");
    public static final Id ASH_PUFF = coded("ash_puff");
    public static final Id HUNTING_SKULL = coded("hunting_skull");
    public static final Id KINDLED_RAMP = coded("kindled_ramp");
    public static final Id CINDER_WAKE = coded("cinder_wake");
    public static final Id EMBER_RETURN = coded("ember_return");
    public static final Id FIRE_THREAD = coded("fire_thread");
    public static final Id HELLFORGE = coded("hellforge");
    public static final Id SKULL_BATTERY = coded("skull_battery");
    public static final Id FURNACE_HEART = coded("furnace_heart");
    public static final Id HEAT_TRAIL = coded("heat_trail");
    public static final Id THERMALS = coded("thermals");
    public static final Id LAVA_CASTING = coded("lava_casting");
    public static final Id HELLROAD = coded("hellroad");
    public static final Id COOLING_FIELD = coded("cooling_field");
    public static final Id IDLE_GLINT = coded("idle_glint");
    public static final Id SCORCHED_RIM = coded("scorched_rim");
    public static final Id BLADE_FLAME = coded("blade_flame");
    public static final Id HOT_SPRING = coded("hot_spring");
    public static final Id SCALD = coded("scald");
    public static final Id EMBER_BLEED = coded("ember_bleed");
    public static final Id FUNGAL_FEAST = coded("fungal_feast");
    public static final Id SMELT_WOUND = coded("smelt_wound");
    public static final Id SOUL_KINDLING = coded("soul_kindling");
    public static final Id KINDLED_BLADE = coded("kindled_blade");
    public static final Id SOULBRAND = coded("soulbrand");
    public static final Id BRICK_MASON_DROP = coded("brick_mason_drop");
    public static final Id FORGE_HANDS_DROP = coded("forge_hands_drop");
    public static final Id BRIMSTONE_GRIT = coded("brimstone_grit");
    public static final Id FIND_POP = coded("find_pop");
    public static final Id CRATER_LIFT = coded("crater_lift");
    public static final Id SKULL_KILL = coded("skull_kill");
    public static final Id SKULL_DENIED = coded("skull_denied");
    public static final Id SKULL_SIGHT = coded("skull_sight");
    public static final Id FUNGUS_BITE = coded("fungus_bite");
    public static final Id FIRE_WARD = coded("fire_ward");
    public static final Id LAVA_STRIDE = coded("lava_stride");
    public static final Id LAVA_FOOTING = coded("lava_footing");
    public static final Id HELLWALKER_SOUL_STEP = coded("hellwalker_soul_step");
    public static final Id HELLFIRE_BURST = coded("hellfire_burst");
    public static final Id STRIDE_WARD = coded("stride_ward");
    public static final Id MAGMA_BRAND = coded("magma_brand");
    public static final Id EMBER_RELEASE = coded("ember_release");
    public static final Id EMBER_BANK = coded("ember_bank");
    public static final Id BRIMSTONE_HARDEN = coded("brimstone_harden");
    public static final Id GRIP_SEAR = coded("grip_sear");
    public static final Id HOUND_BITE = coded("hound_bite");
    public static final Id LEASH_PULL = coded("leash_pull");
    public static final Id SIPHON_DRINK = coded("siphon_drink");
    public static final Id GATE_LANDING = coded("gate_landing");
    public static final Id SKULL_IMPACT = id("skull_impact");
    public static final Id LAVA_STEP = id("lava_step");
    public static final Id SOUL_DOME = id("soul_dome");
    public static final Id LEECH = id("leech");
    public static final Id SOUL_STEP = id("soul_step");
    public static final Id MAGMA_SPATTER = id("magma_spatter");
    public static final Id RESCUE = id("rescue");
    public static final Id LAVA_SWIM = id("lava_swim");
    public static final Id ASH_CLOUD = id("ash_cloud");
    public static final Id RIFT_TEAR = id("rift_tear");
    public static final Id QUICKENED_FLAME = id("quickened_flame");
    public static final Id BORROWED_HEAT = id("borrowed_heat");
    public static final Id GHAST_LAUNCH = id("ghast_launch");
    public static final Id HELLFIRE_VOLLEY = id("hellfire_volley");
    public static final Id LAVA_LEASH = id("lava_leash");
    public static final Id LAVA_SKATE = id("lava_skate");
    public static final Id BRIMSTONE_DASH = coded("brimstone_dash");
    public static final Id BRAND_CLEAVE = coded("brand_cleave");
    public static final Id HELLFIRE_AXE = coded("hellfire_axe");
    public static final Id SPLITTING_HEAT = coded("splitting_heat");
    public static final Id HEAT_SINK = coded("heat_sink");
    public static final Id MOLTEN_WALL = coded("molten_wall");
    public static final Id SKULL_FLASK = id("skull_flask");
    public static final Id SKULL_SIPHON = id("skull_siphon");
    public static final Id SMOLDER = id("smolder");
    public static final Id STRIDER_CHARGE = id("strider_charge");
    public static final Id STRIDER_GATE = id("strider_gate");
    public static final Id WARPED_STEP = id("warped_step");
    public static final Id WITHERING_HOUR = id("withering_hour");
    public static final Id SULPHUR_POOL = coded("sulphur_pool");
    public static final Id SKULL_FLASK_THROW = coded("skull_flask_throw");
    public static final Id STEAM_WALKER = id("steam_walker");

    private Cues() {
    }
  }

  /** Static render layers on players and mobs. */
  public static final class Layers {
    public static final Id MAGMA = LayerLook.declare(id("magma"), LayerLook.tint(Id.minecraft("magma"), 0xE0FF8A30));
    public static final Id BANKED_EMBERS = LayerLook.declare(id("banked_embers"), LayerLook.pips(0xFF7A2A));
    public static final Id BRIMSTONE_CRUST = LayerLook.declare(id("brimstone_crust"), LayerLook.tint(Id.minecraft("netherrack"), 0xCCB04030));
    public static final Id HELLFORGE = LayerLook.declare(id("hellforge"), LayerLook.tint(Id.minecraft("magma"), 0x70FF8A30));
    public static final Id HELLHOUND = LayerLook.declare(id("hellhound"), LayerLook.NONE);
    public static final Id PIGLIN_CALM = LayerLook.declare(id("piglin_calm"), LayerLook.NONE);

    private Layers() {
    }
  }

  /** Movement kernels. */
  public static final class Kernels {
    public static final Id LAVA_SWIM = id("lava_swim");
    public static final Id LAVA_SKATE = id("lava_skate");
    public static final Id GHAST_LAUNCH = id("ghast_launch");
    public static final Id WARPED_STEP = id("warped_step");

    private Kernels() {
    }
  }

  /** Key bindings; each follows a vanilla action until the player rebinds it. */
  public static final class Bindings {
    public static final Binding LAVA_SWIM = Binding.builder(Id.adapt("nether/lava_swim"), VanillaAction.SPRINT)
        .category(SKILL).gesture(Gesture.HOLD).owner(Id.adapt("nether/upgrade/hellwalker")).build();

    private Bindings() {
    }

  }

  /** Temporary blocks that remove themselves by their own scheduled tick. */
  public static final class Blocks {
    /** Strider Paver's basalt: phase 0 forming, 1 solid, 2 remelting. */
    public static final CustomBlock.Definition<CustomBlock.Plain> COOLED_BASALT = CustomBlock.builder(
            AdaptIds.Blocks.COOLED_BASALT, Id.minecraft("basalt"))
        .temporary().state("phase", 3).light(3).build();
    /** Steam Walker's crust: phase 0 hissing, 1 solid, 2 reheating. */
    public static final CustomBlock.Definition<CustomBlock.Plain> STEAM_CRUST = CustomBlock.builder(
            AdaptIds.Blocks.STEAM_CRUST, Id.minecraft("obsidian"))
        .temporary().state("phase", 3).build();

    private Blocks() {
    }
  }

  public static final CustomEffect.Definition LAVA_SIGHT = CustomEffect.builder(AdaptIds.Effects.LAVA_SIGHT,
          Id.minecraft("night_vision"))
      .category(EffectCategory.BENEFICIAL).color(Rgb.of(0xFF8A2B)).build();
  public static final SoundDefinition CRUST_STEP = new SoundDefinition(AdaptIds.Sounds.NETHER_CRUST_STEP,
      Id.minecraft("block.basalt.step"));
  public static final SoundDefinition SKULL_WHISTLE = new SoundDefinition(AdaptIds.Sounds.NETHER_SKULL_WHISTLE,
      Id.minecraft("entity.wither.shoot"));

  private NetherDeclarations() {
  }

  /** A cue of this skill drawn by a coded renderer. */
  private static Id coded(String name) {
    Id id = Id.adapt("nether/" + name);
    CODED.add(id);
    return id;
  }

  private static CueSource source(Id cue) {
    return CueSource.renderer();
  }

  public static void declare(Declarations declarations) {
    Set<Id> declared = new HashSet<>();
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.THROWN_SKULL, EntityKind.THROWN_ITEM,
        Id.minecraft("wither_skull")));
    declarations.entityStyle(new EntityStyle(AdaptIds.EntityStyles.STEAM_POOL, EntityKind.FIELD,
        Id.minecraft("area_effect_cloud")));
    declarations.block(Blocks.COOLED_BASALT);
    declarations.block(Blocks.STEAM_CRUST);
    declarations.effect(LAVA_SIGHT);
    declarations.sound(CRUST_STEP);
    declarations.sound(SKULL_WHISTLE);
    declarations.binding(Bindings.LAVA_SWIM);
    declarations.motion(Kernels.LAVA_SWIM, NetherKernels.lavaSwim(Bindings.LAVA_SWIM.id()));
    declarations.motion(Kernels.LAVA_SKATE, NetherKernels.lavaSkate(Cues.LAVA_SKATE));
    declarations.motion(Kernels.GHAST_LAUNCH, NetherKernels.armedImpulse(Cues.GHAST_LAUNCH));
    declarations.motion(Kernels.WARPED_STEP, NetherKernels.blink(Cues.WARPED_STEP));
    for (Id cue : List.of(Cues.SKULL, Cues.SKULL_IMPACT, Cues.LAVA_STEP, Cues.SOUL_DOME, Cues.LEECH, Cues.SOUL_STEP,
        Cues.MAGMA_SPATTER, Cues.RESCUE, Cues.LAVA_SWIM, Cues.ASH_CLOUD, Cues.RIFT_TEAR,
        Cues.QUICKENED_FLAME, Cues.BORROWED_HEAT, Cues.GHAST_LAUNCH, Cues.HELLFIRE_VOLLEY,
        Cues.LAVA_LEASH, Cues.LAVA_SKATE, Cues.SKULL_FLASK, Cues.SKULL_SIPHON,
        Cues.SMOLDER, Cues.STRIDER_CHARGE, Cues.STRIDER_GATE, Cues.WARPED_STEP, Cues.WITHERING_HOUR,
        Cues.STEAM_WALKER)) {
      declarations.cue(cue, source(cue));
      declared.add(cue);
    }
    for (Id cue : CODED) {
      if (declared.add(cue)) {
        declarations.cue(cue, CueSource.renderer());
      }
    }
    declarations.palette(palette());
  }

  /** Nether's particles in place of the vanilla ones its effects emit. */
  public static SkillPalette palette() {
    return new SkillPalette(SKILL, List.of(
        swap("flame", AdaptParticles.EMBER.type()),
        swap("small_flame", AdaptParticles.EMBER.type()),
        swap("lava", AdaptParticles.EMBER.type()),
        swap("soul", AdaptParticles.SOUL_WISP.type()),
        swap("soul_fire_flame", AdaptParticles.SOUL_WISP.type()),
        swap("smoke", AdaptParticles.ASH_FALL.type()),
        swap("large_smoke", AdaptParticles.ASH_FALL.type()),
        swap("white_ash", AdaptParticles.ASH_FALL.type()),
        swap("ash", AdaptParticles.ASH_FALL.type()),
        swap("crimson_spore", AdaptParticles.BRIMSTONE.type()),
        swap("warped_spore", AdaptParticles.BRIMSTONE.type()),
        swap("crit", AdaptParticles.BRIMSTONE.type()),
        swap("wax_on", AdaptParticles.ORE_GLINT.type())));
  }

  private static SkillPalette.Swap swap(String vanilla, Id particle) {
    return new SkillPalette.Swap(Id.minecraft(vanilla), particle, null);
  }

  private static Id id(String name) {
    return Id.adapt("nether/" + name);
  }
}
