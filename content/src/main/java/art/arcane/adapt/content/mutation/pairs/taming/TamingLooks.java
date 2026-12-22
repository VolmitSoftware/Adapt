package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;

/** Plain-tier particles the Taming pair abilities share. */
final class TamingLooks {
  /** Most pets one activation draws a cue on; the rest still get the effect. */
  static final int PET_CAP = 3;
  private static final Id FALLING_DUST = Id.minecraft("falling_dust");

  private TamingLooks() {
  }

  /** Falling dust of {@code block}, a few grains that drop under their own weight. */
  static ParticleSpec fallingDust(Id block) {
    return new ParticleSpec(FALLING_DUST, new ParticleData.Block(AdaptApi.platform().host().items().blockState(block)));
  }

  /** Falling sand grains. */
  static ParticleSpec sand() {
    return fallingDust(Id.minecraft("sand"));
  }
}
