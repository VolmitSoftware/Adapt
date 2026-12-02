package art.arcane.adapt.content.declare;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.declare.EntityStyle;
import art.arcane.adapt.api.declare.ParticleDefinition;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Declarations no single skill owns: the plain style of each entity kind, the shared cues, Adapt's particles and the
 * orbs.
 */
public final class SharedDeclarations {
  /** Core's experience and knowledge orbs, declared here so modded platforms register them. */
  public static final CustomItem.Definition<CustomItem.Plain> EXPERIENCE_ORB =
      CustomItem.builder(Id.adapt("experience_orb"), Id.minecraft("snowball")).build();
  public static final CustomItem.Definition<CustomItem.Plain> KNOWLEDGE_ORB =
      CustomItem.builder(Id.adapt("knowledge_orb"), Id.minecraft("snowball")).build();

  private SharedDeclarations() {
  }

  public static void declare(Declarations declarations) {
    plain(declarations, EntityKind.EFFECT_ANCHOR, "marker");
    plain(declarations, EntityKind.THROWN_ITEM, "snowball");
    plain(declarations, EntityKind.THROWN_BLOCK, "falling_block");
    plain(declarations, EntityKind.BOLT, "arrow");
    plain(declarations, EntityKind.HOLD_ANCHOR, "armor_stand");
    plain(declarations, EntityKind.HOOK, "arrow");
    plain(declarations, EntityKind.DECOY, "armor_stand");
    plain(declarations, EntityKind.FIELD, "area_effect_cloud");
    declarations.cue(AdaptIds.Cues.SHOCK, CueSource.renderer());
    declarations.cue(AdaptIds.Cues.FLYIN, CueSource.renderer());
    declarations.cue(AdaptIds.Cues.BREAK_WAVE, CueSource.renderer());
    for (Id look : AdaptIds.Cues.FIELD_LOOKS) {
      declarations.cue(look, CueSource.renderer());
    }
    particles(declarations);
    declarations.item(EXPERIENCE_ORB);
    declarations.item(KNOWLEDGE_ORB);
  }

  /** Every {@link AdaptParticles} id with its vanilla fallback, drawn from a sprite set of the same name. */
  private static void particles(Declarations declarations) {
    particle(declarations, AdaptParticles.AFTERIMAGE, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.dust(new Rgb(180, 180, 220), 1.0F));
    particle(declarations, AdaptParticles.ARROW_WAKE, ParticleDefinition.Motion.RIBBON, 16, false, ParticleSpec.of(Id.minecraft("crit")));
    particle(declarations, AdaptParticles.ASH_FALL, ParticleDefinition.Motion.FALL, 30, false, ParticleSpec.of(Id.minecraft("ash")));
    particle(declarations, AdaptParticles.BARK, ParticleDefinition.Motion.FALL, 30, false, ParticleSpec.dust(new Rgb(110, 80, 50), 1.0F));
    particle(declarations, AdaptParticles.BLOOD_DROP, ParticleDefinition.Motion.FALL, 30, false, ParticleSpec.dust(new Rgb(150, 10, 10), 1.0F));
    particle(declarations, AdaptParticles.BLOOD_MOTE, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.dust(new Rgb(170, 20, 20), 1.0F));
    particle(declarations, AdaptParticles.BONE_DUST, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.of(Id.minecraft("white_ash")));
    particle(declarations, AdaptParticles.BONE_SHARD, ParticleDefinition.Motion.SPARK, 8, false, ParticleSpec.dust(new Rgb(230, 225, 210), 1.0F));
    particle(declarations, AdaptParticles.BRIMSTONE, ParticleDefinition.Motion.RISE, 30, true, ParticleSpec.of(Id.minecraft("flame")));
    particle(declarations, AdaptParticles.BUBBLE_STREAM, ParticleDefinition.Motion.RISE, 30, false, ParticleSpec.of(Id.minecraft("bubble")));
    particle(declarations, AdaptParticles.CHI, ParticleDefinition.Motion.ORBIT, 20, true, ParticleSpec.of(Id.minecraft("end_rod")));
    particle(declarations, AdaptParticles.CHRONO_RING, ParticleDefinition.Motion.ORBIT, 20, true, ParticleSpec.of(Id.minecraft("enchant")));
    particle(declarations, AdaptParticles.CLOCK_TICK, ParticleDefinition.Motion.GLINT, 12, true, ParticleSpec.of(Id.minecraft("enchant")));
    particle(declarations, AdaptParticles.DIRT_CLOD, ParticleDefinition.Motion.FALL, 30, false, ParticleSpec.dust(new Rgb(100, 70, 40), 1.0F));
    particle(declarations, AdaptParticles.DUSTWAVE, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.of(Id.minecraft("cloud")));
    particle(declarations, AdaptParticles.EMBER, ParticleDefinition.Motion.RISE, 30, true, ParticleSpec.of(Id.minecraft("flame")));
    particle(declarations, AdaptParticles.FLETCH, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.of(Id.minecraft("white_ash")));
    particle(declarations, AdaptParticles.FORGE_SPARK, ParticleDefinition.Motion.SPARK, 8, true, ParticleSpec.of(Id.minecraft("lava")));
    particle(declarations, AdaptParticles.GLYPH, ParticleDefinition.Motion.DECAL, 40, true, ParticleSpec.of(Id.minecraft("enchant")));
    particle(declarations, AdaptParticles.GUST, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.of(Id.minecraft("cloud")));
    particle(declarations, AdaptParticles.IMPACT_RING, ParticleDefinition.Motion.DECAL, 40, false, ParticleSpec.of(Id.minecraft("sweep_attack")));
    particle(declarations, AdaptParticles.INK, ParticleDefinition.Motion.FALL, 30, false, ParticleSpec.of(Id.minecraft("squid_ink")));
    particle(declarations, AdaptParticles.INSIGHT_MOTE, ParticleDefinition.Motion.ORBIT, 20, true, ParticleSpec.of(Id.minecraft("enchant")));
    particle(declarations, AdaptParticles.INSTINCT, ParticleDefinition.Motion.GLINT, 12, false, ParticleSpec.of(Id.minecraft("crit")));
    particle(declarations, AdaptParticles.KNUCKLE_SPARK, ParticleDefinition.Motion.SPARK, 8, false, ParticleSpec.of(Id.minecraft("crit")));
    particle(declarations, AdaptParticles.LAPIS_MOTE, ParticleDefinition.Motion.DRIFT, 20, true, ParticleSpec.dust(new Rgb(40, 70, 200), 1.0F));
    particle(declarations, AdaptParticles.LEAF_FALL, ParticleDefinition.Motion.FALL, 30, false, ParticleSpec.dust(new Rgb(70, 140, 50), 1.0F));
    particle(declarations, AdaptParticles.LIVING_ARROW_TRAIL, ParticleDefinition.Motion.RIBBON, 16, false, ParticleSpec.of(Id.minecraft("happy_villager")));
    particle(declarations, AdaptParticles.MAP_INK, ParticleDefinition.Motion.DECAL, 40, false, ParticleSpec.of(Id.minecraft("squid_ink")));
    particle(declarations, AdaptParticles.MASS_MOTE, ParticleDefinition.Motion.ORBIT, 20, false, ParticleSpec.of(Id.minecraft("portal")));
    particle(declarations, AdaptParticles.MUD, ParticleDefinition.Motion.FALL, 30, false, ParticleSpec.dust(new Rgb(80, 60, 40), 1.0F));
    particle(declarations, AdaptParticles.ORE_GLINT, ParticleDefinition.Motion.GLINT, 12, true, ParticleSpec.of(Id.minecraft("wax_on")));
    particle(declarations, AdaptParticles.PLAGUE, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.dust(new Rgb(100, 140, 40), 1.0F));
    particle(declarations, AdaptParticles.POCKET_RIFT, ParticleDefinition.Motion.ORBIT, 20, true, ParticleSpec.of(Id.minecraft("portal")));
    particle(declarations, AdaptParticles.POLLEN, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.dust(new Rgb(240, 220, 80), 1.0F));
    particle(declarations, AdaptParticles.ROCK_CHIP, ParticleDefinition.Motion.SPARK, 8, false, ParticleSpec.dust(new Rgb(120, 120, 120), 1.0F));
    particle(declarations, AdaptParticles.RUNE_LINE, ParticleDefinition.Motion.RIBBON, 16, true, ParticleSpec.of(Id.minecraft("enchant")));
    particle(declarations, AdaptParticles.SAND_GRAIN, ParticleDefinition.Motion.FALL, 30, false, ParticleSpec.dust(new Rgb(220, 200, 140), 1.0F));
    particle(declarations, AdaptParticles.SAWDUST, ParticleDefinition.Motion.FALL, 30, false, ParticleSpec.dust(new Rgb(200, 170, 110), 1.0F));
    particle(declarations, AdaptParticles.SCENT, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.dust(new Rgb(200, 160, 200), 1.0F));
    particle(declarations, AdaptParticles.SCUFF, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.of(Id.minecraft("poof")));
    particle(declarations, AdaptParticles.SHADE, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.of(Id.minecraft("smoke")));
    particle(declarations, AdaptParticles.SHADE_RIBBON, ParticleDefinition.Motion.RIBBON, 16, false, ParticleSpec.of(Id.minecraft("smoke")));
    particle(declarations, AdaptParticles.SHOCK_ARC, ParticleDefinition.Motion.SPARK, 8, true, ParticleSpec.of(Id.minecraft("electric_spark")));
    particle(declarations, AdaptParticles.SMOKE_VOLUME, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.of(Id.minecraft("campfire_cosy_smoke")));
    particle(declarations, AdaptParticles.SOUL_WISP, ParticleDefinition.Motion.RISE, 30, true, ParticleSpec.of(Id.minecraft("soul")));
    particle(declarations, AdaptParticles.SPEEDLINE, ParticleDefinition.Motion.RIBBON, 16, false, ParticleSpec.of(Id.minecraft("cloud")));
    particle(declarations, AdaptParticles.SPORE, ParticleDefinition.Motion.DRIFT, 20, false, ParticleSpec.of(Id.minecraft("spore_blossom_air")));
    particle(declarations, AdaptParticles.SPRING, ParticleDefinition.Motion.RISE, 30, false, ParticleSpec.of(Id.minecraft("splash")));
    particle(declarations, AdaptParticles.SPROUT, ParticleDefinition.Motion.RISE, 30, false, ParticleSpec.of(Id.minecraft("happy_villager")));
    particle(declarations, AdaptParticles.STEEL_SPARK, ParticleDefinition.Motion.SPARK, 8, true, ParticleSpec.of(Id.minecraft("crit")));
    particle(declarations, AdaptParticles.TEAR_EDGE, ParticleDefinition.Motion.ORBIT, 20, true, ParticleSpec.of(Id.minecraft("reverse_portal")));
    particle(declarations, AdaptParticles.THREAD, ParticleDefinition.Motion.RIBBON, 16, false, ParticleSpec.dust(new Rgb(240, 240, 240), 1.0F));
    particle(declarations, AdaptParticles.TIDE_GLINT, ParticleDefinition.Motion.GLINT, 12, true, ParticleSpec.of(Id.minecraft("glow")));
    particle(declarations, AdaptParticles.UMBRA_WISP, ParticleDefinition.Motion.RISE, 30, false, ParticleSpec.of(Id.minecraft("squid_ink")));
    particle(declarations, AdaptParticles.WEB_STRAND, ParticleDefinition.Motion.RIBBON, 16, false, ParticleSpec.dust(new Rgb(230, 230, 230), 1.0F));
    particle(declarations, AdaptParticles.WOODCHIP, ParticleDefinition.Motion.FALL, 30, false, ParticleSpec.dust(new Rgb(150, 110, 60), 1.0F));
    particle(declarations, AdaptParticles.XP_GLINT, ParticleDefinition.Motion.GLINT, 12, true, ParticleSpec.dust(new Rgb(120, 230, 80), 1.0F));
  }

  private static void particle(Declarations declarations, ParticleSpec spec, ParticleDefinition.Motion motion, int lifetime,
                               boolean emissive, ParticleSpec fallback) {
    declarations.particle(new ParticleDefinition(spec.type(), spec.type().path(), motion, lifetime, 0.15F, 0.05F,
        ParticleDefinition.Tint.NONE, emissive, fallback));
  }

  private static void plain(Declarations declarations, EntityKind kind, String fallback) {
    declarations.entityStyle(new EntityStyle(kind.id(), kind, Id.minecraft(fallback)));
  }
}
