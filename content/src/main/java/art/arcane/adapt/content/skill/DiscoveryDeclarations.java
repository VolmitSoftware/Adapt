package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersAtlas;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.discovery.CalculatedFallKernel;
import art.arcane.adapt.content.mutation.pairs.discovery.PulseLeapKernel;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.List;

/** What Discovery declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class DiscoveryDeclarations {
  public static final Id SKILL = Id.adapt("discovery");

  public static final Id CUE_UNITY = cue("unity");
  public static final Id CUE_WORLD_ARMOR = cue("world_armor");
  public static final Id CUE_XP_SHIELD = cue("xp_shield");
  public static final Id CUE_MEND_GLINT = cue("mend_glint");
  public static final Id CUE_BRUSHED_FIND = cue("brushed_find");
  public static final Id CUE_WAYPOINT = cue("waypoint");
  public static final Id CUE_COMPASS = cue("compass");
  public static final Id CUE_BANNER = cue("banner");
  public static final Id CUE_FIELD_NOTES = cue("field_notes");
  public static final Id CUE_POLYMATH = cue("polymath");
  public static final Id CUE_APPRAISE = cue("appraise");
  public static final Id CUE_INK_SLASH = cue("ink_slash");
  public static final Id CUE_INK_SPLASH = cue("ink_splash");
  public static final Id CUE_INK_LINE = cue("ink_line");
  public static final Id CUE_FOLD_OUT = cue("fold_out");
  public static final Id CUE_GROUND_RIPPLE = cue("ground_ripple");
  public static final Id CUE_MAP_PIN = cue("map_pin");
  public static final Id CUE_PARRY = cue("parry");
  public static final Id CUE_BOTTLE_POUR = cue("bottle_pour");
  public static final Id CUE_LOREKEEPER = cue("lorekeeper");
  public static final Id CUE_ARMOR_MOTES = cue("armor_motes");
  public static final Id CUE_PAGE_FLUTTER = cue("page_flutter");
  public static final Id CUE_MEND_DROPLETS = cue("mend_droplets");
  public static final Id CUE_BARK_SHIELD = cue("bark_shield");
  public static final Id CUE_DRAWN_LINE = cue("drawn_line");
  public static final Id CUE_CLOVER_GLINT = cue("clover_glint");
  public static final Id CUE_PAW_PRINT = cue("paw_print");
  public static final Id CUE_JAR_GLINT = cue("jar_glint");
  public static final Id CUE_INKED_HEART = cue("inked_heart");
  public static final Id CUE_BRUSH_START = cue("brush_start");
  public static final Id CUE_BRUSH_MISS = cue("brush_miss");
  public static final Id CUE_ARMOR_GLEAM = cue("armor_gleam");
  public static final Id CUE_MAP_FIZZLE = cue("map_fizzle");
  public static final Id CUE_SENSE_PULSE = cue("sense_pulse");
  public static final Id CUE_UNITY_MILESTONE = cue("unity_milestone");
  public static final Id CUE_TRADE_PACT = cue("trade_pact");
  public static final Id CUE_XP_CLUTCH = cue("xp_clutch");
  public static final Id CUE_LUCK_TALLY = cue("luck_tally");
  public static final Id CUE_BRUSH_STROKE = cue("brush_stroke");
  public static final Id CUE_RUBBLE_PAY = cue("rubble_pay");
  public static final Id CUE_STUDY_STRIKE = cue("study_strike");
  public static final Id CUE_DISCOVERY_FIND = cue("discovery_find");

  public static final Id LAYER_INSIGHT_PLATE = LayerLook.declare(layer("insight_plate"), LayerLook.aura(0x7FFFD4));
  public static final Id LAYER_CROSSHAIR = LayerLook.declare(layer("crosshair"), LayerLook.crack(LayerLook.Anchor.HEAD));
  public static final Id LAYER_WEAK_POINT = LayerLook.declare(layer("weak_point"), LayerLook.crack(LayerLook.Anchor.CHEST));

  public static final Id KERNEL_PULSE_LEAP = Id.adapt("discovery/pulse_leap");
  public static final Id KERNEL_CALCULATED_FALL = Id.adapt("discovery/calculated_fall");

  public static final Binding CARTOGRAPHER_PULSE = bind("cartographer_pulse", VanillaAction.USE,
      Id.adapt("discovery/cartographer_pulse"), BindingOwners.pair("discovery", "agility", AbilitySlot.FIRST), BindingOwners.pair("discovery", "kinetics", AbilitySlot.FIRST),
      BindingOwners.pair("discovery", "pickaxe", AbilitySlot.SECOND), BindingOwners.pair("discovery", "architect", AbilitySlot.FIRST), BindingOwners.pair("discovery", "ranged", AbilitySlot.SECOND),
      BindingOwners.pair("discovery", "herbalism", AbilitySlot.THIRD));
  public static final Binding SEEKERS_EYE = bind("seekers_eye", VanillaAction.ATTACK, BindingOwners.pair("discovery", "rift", AbilitySlot.FIRST));
  public static final Binding BETTER_MENDING = bind("better_mending", VanillaAction.ATTACK,
      Id.adapt("discovery/better_mending"), Id.adapt("discovery/upgrade/unity_prime"),
      BindingOwners.pair("discovery", "seaborne", AbilitySlot.THIRD));
  public static final Binding APPRAISE = bind("appraise", VanillaAction.USE,
      Id.adapt("discovery/relic_appraiser"), Id.adapt("discovery/upgrade/explorers_luck"),
      BindingOwners.pair("discovery", "crafting", AbilitySlot.THIRD), BindingOwners.pair("discovery", "chronos", AbilitySlot.SECOND));
  public static final Binding FIRST_SIGHT_RETURN = bind("first_sight_return", VanillaAction.USE,
      BindingOwners.pair("discovery", "chronos", AbilitySlot.FIRST));
  public static final Binding STALLED_SPAWNER = bind("stalled_spawner", VanillaAction.USE,
      BindingOwners.pair("discovery", "chronos", AbilitySlot.THIRD));

  /** The relic stamp: 1 once appraised. */
  public static final ItemComponent.Definition<Byte> APPRAISAL = ItemComponent.of(AdaptIds.Components.APPRAISAL, DataCodecs.BYTE);

  private DiscoveryDeclarations() {
  }

  public static void declare(Declarations declarations) {
    declarations.item(ExplorersAtlas.ITEM);
    declarations.palette(new SkillPalette(SKILL, List.of(
        swap(Particles.ENCHANT, AdaptParticles.INSIGHT_MOTE),
        swap(Particles.END_ROD, AdaptParticles.INSIGHT_MOTE),
        swap(Particles.WAX_ON, AdaptParticles.XP_GLINT),
        swap(Particles.TOTEM, AdaptParticles.XP_GLINT),
        swap(Particles.HAPPY_VILLAGER, AdaptParticles.XP_GLINT),
        swap(Particles.ELECTRIC_SPARK, AdaptParticles.XP_GLINT),
        swap(Particles.REVERSE_PORTAL, AdaptParticles.MAP_INK),
        swap(Particles.SMOKE, AdaptParticles.MAP_INK),
        swap(Particles.CRIT, AdaptParticles.INSIGHT_MOTE)
    )));
    declarations.sound(new SoundDefinition(AdaptIds.Sounds.DISCOVERY_XP_SHIELD, Id.minecraft("item.totem.use")));
    declarations.component(APPRAISAL);
    for (Binding binding : List.of(APPRAISE, CARTOGRAPHER_PULSE, SEEKERS_EYE, BETTER_MENDING, FIRST_SIGHT_RETURN,
        STALLED_SPAWNER)) {
      declarations.binding(binding);
    }
    declarations.motion(KERNEL_PULSE_LEAP, new PulseLeapKernel());
    declarations.motion(KERNEL_CALCULATED_FALL, new CalculatedFallKernel());
    for (Id data : List.of(CUE_UNITY, CUE_WORLD_ARMOR, CUE_XP_SHIELD, CUE_MEND_GLINT, CUE_BRUSHED_FIND, CUE_WAYPOINT,
        CUE_POLYMATH, CUE_APPRAISE, CUE_INK_SLASH, CUE_INK_SPLASH, CUE_INK_LINE, CUE_FOLD_OUT, CUE_GROUND_RIPPLE,
        CUE_MAP_PIN, CUE_PARRY, CUE_BOTTLE_POUR, CUE_LOREKEEPER, CUE_ARMOR_MOTES, CUE_PAGE_FLUTTER, CUE_MEND_DROPLETS, CUE_BARK_SHIELD, CUE_DRAWN_LINE, CUE_CLOVER_GLINT, CUE_PAW_PRINT, CUE_JAR_GLINT, CUE_INKED_HEART,
        cue("novel_craft"), cue("bark_chips"), cue("salvage"), cue("potion_pawn"), cue("remedy"),
        CUE_BRUSH_START, CUE_BRUSH_MISS, CUE_ARMOR_GLEAM, CUE_MAP_FIZZLE, CUE_SENSE_PULSE, CUE_UNITY_MILESTONE,
        CUE_TRADE_PACT, CUE_XP_CLUTCH, CUE_LUCK_TALLY, CUE_BRUSH_STROKE, CUE_RUBBLE_PAY, CUE_STUDY_STRIKE, CUE_DISCOVERY_FIND)) {
      declarations.cue(data, CueSource.renderer());
    }
    for (Id hud : List.of(CUE_COMPASS, CUE_BANNER, CUE_FIELD_NOTES)) {
      declarations.cue(hud, CueSource.renderer());
    }
  }

  private static Id cue(String name) {
    return Id.adapt("discovery/" + name);
  }

  private static Id layer(String name) {
    return Id.adapt("discovery/" + name);
  }

  private static SkillPalette.Swap swap(ParticleSpec vanilla, ParticleSpec particle) {
    return new SkillPalette.Swap(vanilla.type(), particle.type(), (Rgb) null);
  }

  private static Binding bind(String name, VanillaAction action, Id... owners) {
    Binding.Builder builder = Binding.builder(Id.adapt("discovery/" + name), action).category(SKILL);
    for (Id owner : owners) {
      builder.owner(owner);
    }
    return builder.build();
  }
}
