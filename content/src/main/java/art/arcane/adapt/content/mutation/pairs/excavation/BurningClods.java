package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Excavation leading Nether, first ability: soul soil or a crouching throw ignites the target and weakens its attacks.
 */
public final class BurningClods extends PairAbility<BurningClods.Config> {
  public BurningClods(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_soil"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().fireTicksByLevel, level) * 50D, 1), 1);
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0 && (hit.owner().isSneaking()
        || Digging.is(hit.block(), "soul_sand", "soul_soil"))) {
      fire(hit.owner(), hit.target(), hit.impact(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (use.target() == null || !use.target().isValid()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().fireTicksByLevel, use.level());
    use.target().setFireTicks(Math.max(use.target().fireTicks(), ticks));
    use.target().addEffect(EffectInstance.of(Id.minecraft("weakness"), byLevel(getConfig().weaknessTicksByLevel, use.level()), 0));
    cue(use.target().location().add(0D, 0.8D, 0D), new FxCue(Id.adapt("excavation/burning_clod"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter
            .particle(Particles.SOUL_FIRE_FLAME, 10, 0, 0.3D, 0, 0.3D, 0.03D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Crouch to throw a burning clod that weakens the monster it hits. Soul sand and soul soil always burn.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Duration of Weakness on struck monsters in ticks.", impact = "Higher values weaken monsters longer, even those immune to fire.")
    int[] weaknessTicksByLevel = {80, 120, 160};
    @ConfigDoc(value = "Fire on the hit mob at levels 1, 2 and 3, in ticks.", impact = "Higher values burn the target longer.")
    int[] fireTicksByLevel = {40, 60, 80};
  }
}
