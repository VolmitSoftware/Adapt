package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBloodPact;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/**
 * Brewing leading Trag'Oul, third ability: the effects Blood Pact grants you count as your own brews, so they last
 * longer. A Blood Pact effect is one of its pool added by Adapt at exactly Blood Pact's length for your level.
 */
public final class PactVintage extends PairAbility<PactVintage.Config> {
  private static final Set<Id> POOL = Set.of(Id.minecraft("regeneration"), Id.minecraft("resistance"),
      Id.minecraft("fire_resistance"), Id.minecraft("absorption"), Id.minecraft("night_vision"));
  private static final int ABSORPTION_TRIM = 20;

  public PactVintage(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nether_wart"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().longerByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    EffectInstance effect = e.newEffect();
    if (e.isCancelled() || effect == null || e.cause() != EntityPotionEffectEvent.Cause.PLUGIN
        || e.action() == EntityPotionEffectEvent.Action.REMOVED || !POOL.contains(effect.type())
        || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    TragoulBloodPact pact = PairAbility.owned(TragoulBloodPact.ID, TragoulBloodPact.class);
    if (pact == null || !pact.isEnabled()) {
      return;
    }
    int pactTicks = pact.getEffectDurationTicks(Math.max(1, Brews.parentLevel(pact, player)));
    int expected = Id.minecraft("absorption").equals(effect.type()) ? Math.max(40, pactTicks - ABSORPTION_TRIM) : pactTicks;
    if (effect.durationTicks() != expected) {
      return;
    }
    fire(player, null, player.location(), false, effect);
  }

  @Override
  public Outcome run(BlockUse use) {
    EffectInstance effect = context(EffectInstance.class);
    if (effect == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    EffectInstance longer = Brews.stretched(effect, 1D + byLevel(getConfig().longerByLevel, use.level()));
    AdaptApi.scheduler().runEntity(player, () -> {
      EffectInstance current = player.effect(effect.type());
      if (current != null && current.amplifier() == effect.amplifier() && current.durationTicks() <= effect.durationTicks()) {
        player.addEffect(longer);
      }
    }, 1L);
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.BLOOD_RIM), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) ->
            fallback.particle(Particles.CRIMSON_SPORE, 2, -0.27, 1.19, 0, 0.08, 0));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Blood Pact's effects on you last longer, as your own brews do.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much longer Blood Pact's effects last at levels 1, 2 and 3.", impact = "Higher values keep the pact's effects longer.")
    double[] longerByLevel = {0.25D, 0.5D, 0.75D};
  }
}
