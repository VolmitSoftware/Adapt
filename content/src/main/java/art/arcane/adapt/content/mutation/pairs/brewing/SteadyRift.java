package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Rift, third ability: Rift Resistance counts as one of your brews and lasts several times as long.
 * Rift Resistance is the hidden Resistance Adapt gives: ambient, with no particles and no icon. Where Adapt's content is
 * registered, the {@link AdaptIds.Effects#RIFT_RESISTANCE} shown beside it is stretched to match.
 */
public final class SteadyRift extends PairAbility<SteadyRift.Config> {
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private final Map<UUID, Integer> stretched = new ConcurrentHashMap<>();

  public SteadyRift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("obsidian"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().multiplierByLevel, level), 0) + "x", 1);
    statLore(v, Format.duration(getConfig().longestTicks * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    EffectInstance effect = e.newEffect();
    if (e.isCancelled() || effect == null || e.cause() != EntityPotionEffectEvent.Cause.PLUGIN
        || !RESISTANCE.equals(effect.type()) || !effect.ambient() || effect.particles() || effect.icon()
        || effect.isInfinite() || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    Integer ours = stretched.remove(player.uuid());
    if (ours != null && ours == effect.durationTicks()) {
      return;
    }
    fire(player, null, player.location(), false, effect);
  }

  @Override
  public Outcome run(BlockUse use) {
    EffectInstance effect = context(EffectInstance.class);
    if (effect == null || effect.durationTicks() >= getConfig().longestTicks) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int ticks = Math.min(getConfig().longestTicks,
        (int) Math.round(effect.durationTicks() * byLevel(getConfig().multiplierByLevel, use.level())));
    EffectInstance longer = Brews.withDuration(effect, ticks);
    AdaptApi.scheduler().runEntity(player, () -> {
      stretched.put(player.uuid(), ticks);
      player.addEffect(longer);
      EffectInstance shown = player.effect(AdaptIds.Effects.RIFT_RESISTANCE);
      if (shown != null) {
        player.addEffect(Brews.withDuration(shown, ticks));
      }
    }, 1L);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Rift Resistance counts as your brew and lasts several times as long.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as long Rift Resistance lasts at levels 1, 2 and 3.", impact = "Higher values keep it up longer.")
    double[] multiplierByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Longest Rift Resistance can be stretched to, in ticks.", impact = "Higher values allow longer cover in a fight.")
    int longestTicks = 600;
  }
}
