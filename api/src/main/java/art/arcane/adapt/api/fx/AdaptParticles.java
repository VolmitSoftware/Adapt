package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

/**
 * Adapt's own particles. Each is declared with a vanilla fallback, which is what a server or client without the
 * registered sprite draws.
 */
@ApiStatus.Experimental
public final class AdaptParticles {
  public static final ParticleSpec AFTERIMAGE = of("afterimage");
  public static final ParticleSpec ARROW_WAKE = of("arrow_wake");
  public static final ParticleSpec ASH_FALL = of("ash_fall");
  public static final ParticleSpec BARK = of("bark");
  public static final ParticleSpec BLOOD_DROP = of("blood_drop");
  public static final ParticleSpec BLOOD_MOTE = of("blood_mote");
  public static final ParticleSpec BONE_DUST = of("bone_dust");
  public static final ParticleSpec BONE_SHARD = of("bone_shard");
  public static final ParticleSpec BRIMSTONE = of("brimstone");
  public static final ParticleSpec BUBBLE_STREAM = of("bubble_stream");
  public static final ParticleSpec CHI = of("chi");
  public static final ParticleSpec CHRONO_RING = of("chrono_ring");
  public static final ParticleSpec CLOCK_TICK = of("clock_tick");
  public static final ParticleSpec DIRT_CLOD = of("dirt_clod");
  public static final ParticleSpec DUSTWAVE = of("dustwave");
  public static final ParticleSpec EMBER = of("ember");
  public static final ParticleSpec FLETCH = of("fletch");
  public static final ParticleSpec FORGE_SPARK = of("forge_spark");
  public static final ParticleSpec GLYPH = of("glyph");
  public static final ParticleSpec GUST = of("gust");
  public static final ParticleSpec IMPACT_RING = of("impact_ring");
  public static final ParticleSpec INK = of("ink");
  public static final ParticleSpec INSIGHT_MOTE = of("insight_mote");
  public static final ParticleSpec INSTINCT = of("instinct");
  public static final ParticleSpec KNUCKLE_SPARK = of("knuckle_spark");
  public static final ParticleSpec LAPIS_MOTE = of("lapis_mote");
  public static final ParticleSpec LEAF_FALL = of("leaf_fall");
  public static final ParticleSpec LIVING_ARROW_TRAIL = of("living_arrow_trail");
  public static final ParticleSpec MAP_INK = of("map_ink");
  public static final ParticleSpec MASS_MOTE = of("mass_mote");
  public static final ParticleSpec MUD = of("mud");
  public static final ParticleSpec ORE_GLINT = of("ore_glint");
  public static final ParticleSpec PLAGUE = of("plague");
  public static final ParticleSpec POCKET_RIFT = of("pocket_rift");
  public static final ParticleSpec POLLEN = of("pollen");
  public static final ParticleSpec ROCK_CHIP = of("rock_chip");
  public static final ParticleSpec RUNE_LINE = of("rune_line");
  public static final ParticleSpec SAND_GRAIN = of("sand_grain");
  public static final ParticleSpec SAWDUST = of("sawdust");
  public static final ParticleSpec SCENT = of("scent");
  public static final ParticleSpec SCUFF = of("scuff");
  public static final ParticleSpec SHADE = of("shade");
  public static final ParticleSpec SHADE_RIBBON = of("shade_ribbon");
  public static final ParticleSpec SHOCK_ARC = of("shock_arc");
  public static final ParticleSpec SMOKE_VOLUME = of("smoke_volume");
  public static final ParticleSpec SOUL_WISP = of("soul_wisp");
  public static final ParticleSpec SPEEDLINE = of("speedline");
  public static final ParticleSpec SPORE = of("spore");
  public static final ParticleSpec SPRING = of("spring");
  public static final ParticleSpec SPROUT = of("sprout");
  public static final ParticleSpec STEEL_SPARK = of("steel_spark");
  public static final ParticleSpec TEAR_EDGE = of("tear_edge");
  public static final ParticleSpec THREAD = of("thread");
  public static final ParticleSpec TIDE_GLINT = of("tide_glint");
  public static final ParticleSpec UMBRA_WISP = of("umbra_wisp");
  public static final ParticleSpec WEB_STRAND = of("web_strand");
  public static final ParticleSpec WOODCHIP = of("woodchip");
  public static final ParticleSpec XP_GLINT = of("xp_glint");

  private AdaptParticles() {
  }

  private static ParticleSpec of(String path) {
    return ParticleSpec.of(Id.adapt(path));
  }
}
