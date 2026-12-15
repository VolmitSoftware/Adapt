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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Hunter, third ability: the Regeneration, Speed, Strength and Resistance Hunter's on-hit adaptations
 * give you last longer, stretched like the potions from your own stand. Those are the shown effects of those kinds
 * Adapt adds while you are being hit.
 */
public final class BrewedInstinct extends PairAbility<BrewedInstinct.Config> {
  private static final Set<Id> INSTINCTS = Set.of(Id.minecraft("regeneration"), Id.minecraft("speed"),
      Id.minecraft("strength"), Id.minecraft("resistance"));
  private final Map<UUID, Hit> hits = new ConcurrentHashMap<>();

  public BrewedInstinct(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().longerByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      hits.put(player.uuid(), new Hit(System.currentTimeMillis(), ConcurrentHashMap.newKeySet()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    EffectInstance effect = e.newEffect();
    if (e.isCancelled() || effect == null || hits.isEmpty() || e.cause() != EntityPotionEffectEvent.Cause.PLUGIN
        || !INSTINCTS.contains(effect.type()) || effect.ambient() || effect.isInfinite()
        || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Hit hit = hits.get(player.uuid());
    if (hit == null || System.currentTimeMillis() - hit.at() > getConfig().windowMillis || !hit.done().add(effect.type())) {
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
    int ticks = Brews.stretched(effect, 1D + byLevel(getConfig().longerByLevel, use.level())).durationTicks();
    AdaptApi.scheduler().runEntity(player, () -> {
      EffectInstance current = player.effect(effect.type());
      if (current != null && current.amplifier() == effect.amplifier() && current.durationTicks() < ticks) {
        player.addEffect(Brews.withDuration(current, ticks));
      }
    }, 1L);
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.SCENT_TINT), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) ->
            fallback.particle(Particles.SPORE_BLOSSOM_AIR, 1, 0.25, 1.32, 0, 0, 0));
    return Outcome.INSTANT;
  }

  private record Hit(long at, Set<Id> done) {
  }

  @ConfigDescription("The buffs Hunter's on-hit adaptations give you last longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much longer the buffs last at levels 1, 2 and 3.", impact = "Higher values keep the buffs up longer.")
    double[] longerByLevel = {0.25D, 0.4D, 0.6D};
    @ConfigDoc(value = "How soon after a hit a buff counts as Hunter's, in milliseconds.", impact = "Higher values catch slower buffs.")
    long windowMillis = 150L;
  }
}
