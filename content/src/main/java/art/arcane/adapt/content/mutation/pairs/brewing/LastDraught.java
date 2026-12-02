package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Chronos, third ability: when Hourglass Guard saves you, the first Healing or Regeneration potion you
 * brewed in your hotbar is drunk at once. A save is a hit Hourglass Guard cancelled while it moved its own cooldown
 * deadline forward.
 */
public final class LastDraught extends PairAbility<LastDraught.Config> {
  private static final List<Id> TONICS = List.of(Brews.INSTANT_HEALTH, Brews.REGENERATION);
  private static final int HOTBAR = 9;
  private final Map<UUID, Long> deadlines = new ConcurrentHashMap<>();

  public LastDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_carrot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lingeringByLevel, level), 1) + "x", 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST, ignoreCancelled = false)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      deadlines.put(player.uuid(), player.data().getOrDefault(ChronosHourglassGuard.DEATH_SAVE.deadlineKey(), 0L));
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Long before = deadlines.remove(player.uuid());
    long now = player.data().getOrDefault(ChronosHourglassGuard.DEATH_SAVE.deadlineKey(), 0L);
    if (before != null && e.isCancelled() && now > before) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int slot = Brews.findBrew(player, HOTBAR, (List<EffectInstance> effects) -> Brews.carries(effects, TONICS));
    if (slot < 0) {
      return Outcome.MISSED;
    }
    double multiplier = byLevel(getConfig().lingeringByLevel, use.level());
    List<EffectInstance> effects = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(player.inventory().item(slot))) {
      effects.add(Brews.stretched(effect, multiplier));
    }
    Brews.fly(player.inventory().item(slot), player.location().add(0D, 0.8D, 0D), player);
    Brews.useUp(player, slot);
    Brews.apply(player, effects, null);
    cue(player.location().add(0D, 1D, 0D), FxCue.of(BrewingDeclarations.Cues.LAST_HEARTBEAT), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .particle(Particles.HEART, 6, 0.3D, 0.5D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("When Hourglass Guard saves you, a healing brew of yours in the hotbar is drunk at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as long the potion's effects run, at levels 1, 2 and 3.", impact = "Higher values stretch the saving potion further.")
    double[] lingeringByLevel = {1D, 1.5D, 2D};
  }
}
