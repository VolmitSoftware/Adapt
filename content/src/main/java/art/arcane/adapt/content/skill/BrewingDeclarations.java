package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.brewing.upgraded.AlchemistsBandolier;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.CustomPotion;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.BrewingKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What Brewing declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class BrewingDeclarations {
  public static final Id SKILL = Id.adapt("brewing");

  public static final Id FUME = Id.adapt("brewing/fume");
  public static final Id BUBBLE_POP = Id.adapt("brewing/bubble_pop");
  public static final Id DRIP = Id.adapt("brewing/drip");

  public static final ItemComponent.Definition<Integer> BREW_STRENGTH =
      ItemComponent.of(AdaptIds.Components.BREW_STRENGTH, DataCodecs.INT);
  public static final ItemComponent.Definition<Integer> AGED = ItemComponent.of(AdaptIds.Components.AGED, DataCodecs.INT);
  public static final ItemComponent.Definition<String> VIAL_ENCHANT =
      ItemComponent.of(AdaptIds.Components.VIAL_ENCHANT, DataCodecs.STRING);
  /** Quarters left in a bottle, 1 to 4. */
  public static final ItemComponent.Definition<Integer> DOSES = ItemComponent.of(Id.adapt("doses"), DataCodecs.INT);
  /** The extra effect a fungal base carries forward, as {@code effect;ticks}. */
  public static final ItemComponent.Definition<String> FUNGAL_EXTRA =
      ItemComponent.of(Id.adapt("fungal_extra"), DataCodecs.STRING);
  /** A Witch's Shelf mix: a splash potion of its own that throws the effects it carries. */
  public static final CustomItem.Definition<CustomItem.Plain> MIXED_SPLASH =
      CustomItem.builder(AdaptIds.Items.MIXED_SPLASH, Id.minecraft("splash_potion")).maxStackSize(1).build();

  public static final Id BRINE_EFFECT = AdaptIds.Potions.BRINE_DRAUGHT;
  public static final Id TIDE_EFFECT = AdaptIds.Potions.TIDE_DRAUGHT;
  public static final Id EAGLE_EFFECT = AdaptIds.Potions.EAGLE_DRAUGHT;
  public static final Id WHETSTONE_EFFECT = AdaptIds.Potions.WHETSTONE_OIL;

  /** Knockback resistance one level of {@code adapt:weighted} adds. */
  public static final double WEIGHT_STEP = 0.1D;

  public static final Id SPRINGING_MIST = Id.adapt("brewing/springing_mist");
  public static final Id BOTTLED_BLINK = Id.adapt("brewing/bottled_blink");
  public static final Id BANDOLIER_PICK = Id.adapt("brewing/bandolier_pick");
  public static final Binding BIND_BANDOLIER_PICK = Binding.builder(BANDOLIER_PICK, VanillaAction.SWAP_HANDS)
      .category(SKILL).owner(Id.adapt("brewing/upgrade/master_distiller")).build();
  public static final Binding BIND_BANDOLIER_BACK = Binding.builder(Id.adapt("brewing/bandolier_back"),
      VanillaAction.SWAP_HANDS).category(SKILL).owner(Id.adapt("brewing/upgrade/master_distiller")).build();
  public static final Binding BIND_VANISHING_DECOY = Binding.builder(Id.adapt("brewing/vanishing_decoy"),
      VanillaAction.SNEAK).category(SKILL).gesture(Gesture.HOLD)
      .owner(BindingOwners.pair("brewing", "stealth", AbilitySlot.SECOND)).build();
  /** Swap hands while blocking: the guard draught. */
  public static final Binding BIND_GUARD_DRAUGHT = Binding.builder(Id.adapt("brewing/guard_draught"),
      VanillaAction.SWAP_HANDS).category(SKILL).owner(BindingOwners.pair("brewing", "blocking", AbilitySlot.THIRD)).build();

  /** The skill's named cues. */
  public static final class Cues {
    public static final Id SUPERHEAT = cue("superheat");
    public static final Id LINGERING_CURL = cue("lingering_curl");
    public static final Id ABSORPTION_RING = cue("absorption_ring");
    public static final Id BLINDNESS_INK = cue("blindness_ink");
    public static final Id DARKNESS_SOULS = cue("darkness_souls");
    public static final Id DECAY_ASH = cue("decay_ash");
    public static final Id HASTE_CHIME = cue("haste_chime");
    public static final Id HEALTH_HEARTS = cue("health_hearts");
    public static final Id NAUSEA_HELIX = cue("nausea_helix");
    public static final Id SPLASH_RING = cue("splash_ring");
    public static final Id ELIXIR_SWIRL = cue("elixir_swirl");
    public static final Id RIFT_SEAM = cue("rift_seam");
    public static final Id BRAWLER_GRIP = cue("brawler_grip");
    public static final Id PET_FLICK = cue("pet_flick");
    public static final Id KNUCKLE_SPARKS = cue("knuckle_sparks");
    public static final Id CHARMED_FLASK = cue("charmed_flask");
    public static final Id ECHO_GHOST = cue("echo_ghost");
    public static final Id QUICKENED_FRAMES = cue("quickened_frames");
    public static final Id FLASK_BEARER = cue("flask_bearer");
    public static final Id QUENCH_STEAM = cue("quench_steam");
    public static final Id TIMER_DRAIN = cue("timer_drain");
    public static final Id SIEGE_FLASK = cue("siege_flask");
    public static final Id BLOOD_FILL = cue("blood_fill");
    public static final Id SHADE_SMOKE = cue("shade_smoke");
    public static final Id SPLITTING_DRAUGHT = cue("splitting_draught");
    public static final Id DECOY_SMOKE = cue("decoy_smoke");
    public static final Id ARROW_DIP = cue("arrow_dip");
    public static final Id GROWTH_PULSE = cue("growth_pulse");
    public static final Id SOULFIRE_DISTILLERY = cue("soulfire_distillery");
    public static final Id FIST_BADGE = cue("fist_badge");
    public static final Id HOMING_DRAUGHT = cue("homing_draught");
    public static final Id BLOOD_RIM = cue("blood_rim");
    public static final Id FUNGAL_SPORES = cue("fungal_spores");
    public static final Id MINERAL_CRACKLE = cue("mineral_crackle");
    public static final Id FROST_STEEP = cue("frost_steep");
    public static final Id REAPING_SPLASH = cue("reaping_splash");
    public static final Id ENDER_DROP = cue("ender_drop");
    public static final Id GROVE_TONIC = cue("grove_tonic");
    public static final Id RED_WISP = cue("red_wisp");
    public static final Id BOTTLE_SHATTER = cue("bottle_shatter");
    public static final Id STRANGLING_IVY = cue("strangling_ivy");
    public static final Id VIAL_GLINT = cue("vial_glint");
    public static final Id FATIGUE_SAG = cue("fatigue_sag");
    public static final Id HUNGER_GNAW = cue("hunger_gnaw");
    public static final Id SATURATION_STEAM = cue("saturation_steam");
    public static final Id RESISTANCE_PLATE = cue("resistance_plate");
    public static final Id SUPERHEAT_FINISH = cue("superheat_finish");
    public static final Id BRIMMING_RUNES = cue("brimming_runes");
    public static final Id SHARED_POOL = cue("shared_pool");
    public static final Id MIX_POUR = cue("mix_pour");
    public static final Id BLINDNESS_BREW = cue("blindness_brew");
    public static final Id DECAY_BREW = cue("decay_brew");
    public static final Id DISTILL_EXTEND = cue("distill_extend");
    public static final Id ACID_PIT = cue("acid_pit");
    public static final Id CUT_MARK_HIT = cue("cut_mark_hit");
    public static final Id MIST_BOUNCE = cue("mist_bounce");
    public static final Id OIL_SHEEN = cue("oil_sheen");
    public static final Id RENDING_MIST = cue("rending_mist");
    public static final Id INK_SPREAD = cue("ink_spread");
    public static final Id POISONERS_CLOUD = cue("poisoners_cloud");
    public static final Id MIST_DRIP = cue("mist_drip");
    public static final Id SPRING_PAD = cue("spring_pad");
    public static final Id LURE_CLOUD = cue("lure_cloud");
    public static final Id ADRENAL_BREW = cue("adrenal_brew");
    public static final Id QUICKSILVER = cue("quicksilver");
    public static final Id BLAST_VAULT = cue("blast_vault");
    public static final Id HIT_AND_RUN = cue("hit_and_run");
    public static final Id MORTAR_FLASK = cue("mortar_flask");
    public static final Id GLASSWORK_FLASK = cue("glasswork_flask");
    public static final Id TONIC_SPIRE = cue("tonic_spire");
    public static final Id BASH_FLASK = cue("bash_flask");
    public static final Id BULWARK_CLOUD = cue("bulwark_cloud");
    public static final Id GUARD_DRAUGHT = cue("guard_draught");
    public static final Id INFUSED_GEAR = cue("infused_gear");
    public static final Id COMPACT_VIALS = cue("compact_vials");
    public static final Id MOSAIC_FLASK = cue("mosaic_flask");
    public static final Id SEERS_DRAUGHT = cue("seers_draught");
    public static final Id LAID_BARE = cue("laid_bare");
    public static final Id SPECIMEN_JAR = cue("specimen_jar");
    public static final Id MENDED_HOUR = cue("mended_hour");
    public static final Id ECHO_SPLASH = cue("echo_splash");
    public static final Id STOPWATCH_FLASK = cue("stopwatch_flask");
    public static final Id QUICKMUD = cue("quickmud");
    public static final Id SAPPERS_FLASK = cue("sappers_flask");
    public static final Id MUDSLINGER = cue("mudslinger");

    private Cues() {
    }

    private static Id cue(String name) {
      return Id.adapt("brewing/" + name);
    }
  }

  /**
   * One registered potion: its effects and tint. None has a global brewing mix; each brews only through the
   * skill-gated recipe of the adaptation or pair ability that unlocks it.
   */
  public record Brew(Id id, Rgb tint, List<EffectInstance> effects) {
  }

  private static final Map<Id, Brew> BREWS = new LinkedHashMap<>();

  static {
    brew(AdaptIds.Potions.ABSORPTION, 0xF7D51D, effect("absorption", 1200, 0));
    brew(strong(AdaptIds.Potions.ABSORPTION), 0xF7D51D, effect("absorption", 600, 1));
    brew(AdaptIds.Potions.BLINDNESS, 0x16161D, effect("blindness", 600, 0));
    brew(strong(AdaptIds.Potions.BLINDNESS), 0x16161D, effect("blindness", 300, 1));
    brew(AdaptIds.Potions.DARKNESS, 0x0E3A4A, effect("darkness", 600, 0));
    brew(AdaptIds.Potions.DECAY, 0x6E6A66, effect("wither", 320, 0));
    brew(strong(AdaptIds.Potions.DECAY), 0x6E6A66, effect("wither", 160, 1));
    brew(AdaptIds.Potions.FATIGUE, 0x5DA03A, effect("mining_fatigue", 1200, 0));
    brew(strong(AdaptIds.Potions.FATIGUE), 0x5DA03A, effect("mining_fatigue", 600, 1));
    brew(AdaptIds.Potions.HASTE, 0x9A5CC6, effect("haste", 1200, 0));
    brew(strong(AdaptIds.Potions.HASTE), 0x9A5CC6, effect("haste", 600, 1));
    brew(AdaptIds.Potions.HEALTH_BOOST, 0xE0533A, effect("health_boost", 1200, 0));
    brew(strong(AdaptIds.Potions.HEALTH_BOOST), 0xE0533A, effect("health_boost", 1200, 1));
    brew(AdaptIds.Potions.HUNGER, 0x587C2A, effect("hunger", 1200, 0));
    brew(strong(AdaptIds.Potions.HUNGER), 0x587C2A, effect("hunger", 600, 1));
    brew(AdaptIds.Potions.NAUSEA, 0x8A4FA0, effect("nausea", 600, 0));
    brew(strong(AdaptIds.Potions.NAUSEA), 0x8A4FA0, effect("nausea", 300, 1));
    brew(AdaptIds.Potions.RESISTANCE, 0x9DA3A8, effect("resistance", 1200, 0));
    brew(strong(AdaptIds.Potions.RESISTANCE), 0x9DA3A8, effect("resistance", 600, 1));
    brew(AdaptIds.Potions.SATURATION, 0xE3C45A, effect("saturation", 1, 4));
    brew(strong(AdaptIds.Potions.SATURATION), 0xE3C45A, effect("saturation", 1, 8));
    brew(AdaptIds.Potions.ELIXIR, 0xFFE38A, effect("absorption", 1200, 0),
        effect("health_boost", 1200, 0), effect("resistance", 1200, 0), effect("saturation", 1, 4),
        effect("haste", 1200, 0));
    brew(AdaptIds.Potions.BRAWLERS_DRAUGHT, 0x8C8F94, EffectInstance.of(AdaptIds.Effects.BRAWLER, 1200, 1).withParticles(true));
    brew(AdaptIds.Potions.BRINE_DRAUGHT, 0x2E8B57, EffectInstance.of(BRINE_EFFECT, 3600, 0).withParticles(true));
    brew(AdaptIds.Potions.TIDE_DRAUGHT, 0x40E0D0, EffectInstance.of(TIDE_EFFECT, 3600, 0).withParticles(true));
    brew(AdaptIds.Potions.EAGLE_DRAUGHT, 0xD8C9A3, EffectInstance.of(EAGLE_EFFECT, 3600, 0).withParticles(true));
    brew(AdaptIds.Potions.RIFT_DRAUGHT, 0x2A7F72);
    brew(AdaptIds.Potions.WHETSTONE_OIL, 0xB8C2C8, EffectInstance.of(WHETSTONE_EFFECT, 3600, 0).withParticles(true));
    brew(AdaptIds.Potions.CRIMSON_BASE, 0xA8323A, effect("fire_resistance", 200, 0));
    brew(AdaptIds.Potions.WARPED_BASE, 0x2E9C8C, effect("slow_falling", 200, 0));
    tincture("poppy", 0xC8302A, "night_vision");
    tincture("cornflower", 0x4A6FD8, "jump_boost");
    tincture("allium", 0xB66AD8, "fire_resistance");
    tincture("lily_of_the_valley", 0xEDEDE0, "poison");
    tincture("oxeye_daisy", 0xF2E8B0, "regeneration");
    tincture("azure_bluet", 0xC8D8E8, "blindness");
    tincture("red_tulip", 0xD8402E, "weakness");
    tincture("wither_rose", 0x2A2420, "wither");
    soulfire("strength", 1800, 2);
    soulfire("fire_resistance", 3600, 1);
    soulfire("speed", 1800, 2);
    soulfire("regeneration", 450, 2);
  }

  private BrewingDeclarations() {
  }

  /** Whether declared potions, effects and blocks are real game content where this runs. */
  public static boolean registered() {
    return Declarations.registered();
  }

  /** The strong form of a registered brew. */
  public static Id strong(Id potion) {
    return Id.adapt("strong_" + potion.path());
  }

  /** The tincture a flower brews. */
  public static Id tincture(Id flower) {
    return Id.adapt(flower.path() + "_tincture");
  }

  /** The Soulfire Distillery bottle that raises {@code effect} one amplifier. */
  public static Id soulfire(String effect) {
    return Id.adapt("soulfire_" + effect);
  }

  public static Map<Id, Brew> brews() {
    return BREWS;
  }

  /** The effects a registered potion gives; empty for an id that is not one of the skill's brews. */
  public static List<EffectInstance> effectsOf(Id potion) {
    Brew brew = potion == null ? null : BREWS.get(potion);
    return brew == null ? List.of() : brew.effects();
  }

  public static void declare(Declarations declarations) {
    declarations.item(AlchemistsBandolier.ITEM);
    for (Brew brew : BREWS.values()) {
      CustomPotion.Builder potion = CustomPotion.builder(brew.id()).color(brew.tint());
      for (EffectInstance effect : brew.effects()) {
        potion.effect(effect);
      }
      declarations.potion(potion.build());
    }
    effect(declarations, AdaptIds.Effects.BRAWLER, "strength", EffectCategory.BENEFICIAL, 0x8C8F94);
    effect(declarations, AdaptIds.Effects.HOBBLED, "slowness", EffectCategory.HARMFUL, 0x5A4A3A);
    declarations.effect(CustomEffect.builder(AdaptIds.Effects.WEIGHTED, Id.minecraft("slowness"))
        .category(EffectCategory.NEUTRAL).color(Rgb.of(0x4E5560))
        .modifier(Attributes.KNOCKBACK_RESISTANCE, WEIGHT_STEP, AttributeOperation.ADD_VALUE).build());
    effect(declarations, BRINE_EFFECT, "regeneration", EffectCategory.BENEFICIAL, 0x2E8B57);
    effect(declarations, TIDE_EFFECT, "dolphins_grace", EffectCategory.BENEFICIAL, 0x40E0D0);
    effect(declarations, EAGLE_EFFECT, "night_vision", EffectCategory.BENEFICIAL, 0xD8C9A3);
    effect(declarations, WHETSTONE_EFFECT, "strength", EffectCategory.BENEFICIAL, 0xB8C2C8);
    declarations.item(MIXED_SPLASH);
    declarations.component(BREW_STRENGTH);
    declarations.component(AGED);
    declarations.component(VIAL_ENCHANT);
    declarations.component(DOSES);
    declarations.component(FUNGAL_EXTRA);
    declarations.particle(new ParticleDefinition(FUME, "brewing_fume", ParticleDefinition.Motion.RISE, 24, 0.08F, 0.16F,
        ParticleDefinition.Tint.CALLER, false, ParticleSpec.of(Id.minecraft("effect"))));
    declarations.particle(new ParticleDefinition(BUBBLE_POP, "brewing_bubble_pop", ParticleDefinition.Motion.GLINT, 6, 0.12F,
        0.2F, ParticleDefinition.Tint.SKILL, false, Particles.BUBBLE_POP));
    declarations.particle(new ParticleDefinition(DRIP, "brewing_drip", ParticleDefinition.Motion.FALL, 18, 0.1F, 0.08F,
        ParticleDefinition.Tint.CALLER, false, ParticleSpec.of(Id.minecraft("dripping_water"))));
    declarations.palette(new SkillPalette(SKILL, List.of(
        new SkillPalette.Swap(Id.minecraft("entity_effect"), FUME, null),
        new SkillPalette.Swap(Id.minecraft("effect"), FUME, null),
        new SkillPalette.Swap(Id.minecraft("witch"), FUME, Rgb.of(0x8A4FA0)),
        new SkillPalette.Swap(Id.minecraft("bubble_pop"), BUBBLE_POP, null),
        new SkillPalette.Swap(Id.minecraft("bubble"), BUBBLE_POP, null),
        new SkillPalette.Swap(Id.minecraft("splash"), DRIP, null),
        new SkillPalette.Swap(Id.minecraft("dripping_water"), DRIP, null),
        new SkillPalette.Swap(Id.minecraft("falling_water"), DRIP, null))));
    for (Id cue : cueIds()) {
      declarations.cue(cue, CueSource.renderer());
    }
    declarations.binding(BIND_BANDOLIER_PICK);
    declarations.binding(BIND_BANDOLIER_BACK);
    declarations.binding(BIND_VANISHING_DECOY);
    declarations.binding(BIND_GUARD_DRAUGHT);
    declarations.motion(SPRINGING_MIST, BrewingKernels.springOnLanding(0.25D, 0.9D));
    declarations.motion(BOTTLED_BLINK, BrewingKernels.blink(6.0D, 3));
  }

  /** Every cue id the skill declares, in declaration order. */
  public static List<Id> cueIds() {
    return List.of(Cues.SUPERHEAT, Cues.LINGERING_CURL, Cues.ABSORPTION_RING, Cues.BLINDNESS_INK, Cues.DARKNESS_SOULS,
        Cues.DECAY_ASH, Cues.HASTE_CHIME, Cues.HEALTH_HEARTS, Cues.NAUSEA_HELIX, Cues.SPLASH_RING, Cues.ELIXIR_SWIRL,
        Cues.BRAWLER_GRIP, Cues.PET_FLICK, Cues.RIFT_SEAM, Cues.KNUCKLE_SPARKS, Cues.CHARMED_FLASK, Cues.ECHO_GHOST, Cues.QUICKENED_FRAMES, Cues.FLASK_BEARER,
        Cues.QUENCH_STEAM, Cues.TIMER_DRAIN, Cues.SIEGE_FLASK, Cues.BLOOD_FILL,
        Cues.SHADE_SMOKE, Cues.SPLITTING_DRAUGHT, Cues.DECOY_SMOKE, Cues.ARROW_DIP,
        Cues.GROWTH_PULSE, Cues.SOULFIRE_DISTILLERY, Cues.FIST_BADGE, Cues.HOMING_DRAUGHT, Cues.BLOOD_RIM, Cues.FUNGAL_SPORES, Cues.MINERAL_CRACKLE,
        Cues.FROST_STEEP, Cues.REAPING_SPLASH, Cues.ENDER_DROP,
        Cues.GROVE_TONIC, Cues.RED_WISP, Cues.BOTTLE_SHATTER, Cues.STRANGLING_IVY, Cues.VIAL_GLINT,
        Cues.FATIGUE_SAG, Cues.HUNGER_GNAW, Cues.SATURATION_STEAM, Cues.RESISTANCE_PLATE, Cues.SUPERHEAT_FINISH,
        Cues.BRIMMING_RUNES, Cues.SHARED_POOL,
        Cues.MIX_POUR, Cues.BLINDNESS_BREW, Cues.DECAY_BREW, Cues.DISTILL_EXTEND, Cues.ACID_PIT,
        Cues.CUT_MARK_HIT, Cues.MIST_BOUNCE, Cues.OIL_SHEEN,
        Cues.RENDING_MIST, Cues.INK_SPREAD, Cues.POISONERS_CLOUD, Cues.MIST_DRIP, Cues.SPRING_PAD,
        Cues.LURE_CLOUD, Cues.ADRENAL_BREW, Cues.QUICKSILVER, Cues.BLAST_VAULT, Cues.HIT_AND_RUN,
        Cues.MORTAR_FLASK, Cues.GLASSWORK_FLASK, Cues.TONIC_SPIRE, Cues.BASH_FLASK, Cues.BULWARK_CLOUD, Cues.GUARD_DRAUGHT,
        Cues.INFUSED_GEAR, Cues.COMPACT_VIALS, Cues.MOSAIC_FLASK,
        Cues.SEERS_DRAUGHT, Cues.LAID_BARE, Cues.SPECIMEN_JAR,
        Cues.MENDED_HOUR, Cues.ECHO_SPLASH, Cues.STOPWATCH_FLASK,
        Cues.QUICKMUD, Cues.SAPPERS_FLASK, Cues.MUDSLINGER);
  }

  private static void brew(Id id, int tint, EffectInstance... effects) {
    BREWS.put(id, new Brew(id, Rgb.of(tint), List.of(effects)));
  }

  private static void tincture(String flower, int tint, String effect) {
    Id id = tincture(Id.minecraft(flower));
    BREWS.put(id, new Brew(id, Rgb.of(tint), List.of(effect(effect, 600, 0))));
  }

  private static void soulfire(String effect, int ticks, int amplifier) {
    Id id = soulfire(effect);
    BREWS.put(id, new Brew(id, Rgb.of(0x4FD2E0), List.of(effect(effect, ticks, amplifier))));
  }

  private static EffectInstance effect(String type, int ticks, int amplifier) {
    return EffectInstance.of(Id.minecraft(type), ticks, amplifier).withParticles(true);
  }

  private static void effect(Declarations declarations, Id id, String fallback, EffectCategory category, int color) {
    declarations.effect(CustomEffect.builder(id, Id.minecraft(fallback)).category(category).color(Rgb.of(color))
        .build());
  }
}
