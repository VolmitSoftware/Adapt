package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.Environment;

import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/** Hunter leading Nether, third ability: your snares in the Nether set fire to whatever trips them. */
public final class EmberSnare extends PairAbility<EmberSnare.Config> {
  private final BiConsumer<PlayerRef, LivingRef> listener = this::caught;
  private final BiPredicate<PlayerRef, Loc> ember = this::lit;

  public EmberSnare(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
    HunterSnares.CATCH_LISTENERS.add(listener);
    HunterSnares.EMBER.add(ember);
  }

  private boolean lit(PlayerRef owner, Loc at) {
    return getActiveLevel(owner) > 0 && at.world() != null && at.world().environment() == Environment.NETHER;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().fireTicksByLevel, level) * 50L, 0), 1);
  }

  private void caught(PlayerRef owner, LivingRef caught) {
    if (getActiveLevel(owner) > 0 && caught.world() != null && caught.world().environment() == Environment.NETHER) {
      fire(owner, caught, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef caught = use.target();
    if (caught == null || !canPVE(use.player(), caught)) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().fireTicksByLevel, use.level());
    AdaptApi.scheduler().runEntity(caught, () -> {
      caught.setFireTicks(Math.max(caught.fireTicks(), ticks));
      cue(caught.location(), FxCue.of(HunterPairCues.EMBER_SNARE), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
          (FxEmitter emitter) -> emitter.burst(Particles.FLAME, 8, 0.3D));
    });
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    HunterSnares.CATCH_LISTENERS.remove(listener);
    HunterSnares.EMBER.remove(ember);
    super.unregister();
  }

  @ConfigDescription("Snares in the Nether set fire to whatever trips them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the caught mob burns at levels 1, 2 and 3, in ticks.", impact = "Higher values burn snared mobs longer.")
    int[] fireTicksByLevel = {40, 60, 80};
  }
}
