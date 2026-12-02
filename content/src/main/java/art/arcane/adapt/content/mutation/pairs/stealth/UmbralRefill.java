package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Stealth leading Brewing, third ability: a crouched kill tops up the good potion effects you drank or were splashed
 * with, never past the time each potion started with.
 */
public final class UmbralRefill extends PairAbility<UmbralRefill.Config> {
  private static final Rgb BREWING = new Rgb(176, 96, 210);
  private static final Map<Id, Rgb> TINTS = Map.ofEntries(
      Map.entry(Id.minecraft("speed"), new Rgb(51, 235, 255)), Map.entry(Id.minecraft("strength"), new Rgb(255, 199, 0)),
      Map.entry(Id.minecraft("regeneration"), new Rgb(205, 92, 171)),
      Map.entry(Id.minecraft("fire_resistance"), new Rgb(255, 153, 0)),
      Map.entry(Id.minecraft("water_breathing"), new Rgb(152, 218, 192)),
      Map.entry(Id.minecraft("night_vision"), new Rgb(194, 255, 102)),
      Map.entry(Id.minecraft("invisibility"), new Rgb(246, 246, 246)),
      Map.entry(Id.minecraft("jump_boost"), new Rgb(253, 255, 132)),
      Map.entry(Id.minecraft("resistance"), new Rgb(145, 70, 240)), Map.entry(Id.minecraft("absorption"), new Rgb(37, 82, 165)),
      Map.entry(Id.minecraft("slow_falling"), new Rgb(243, 207, 185)), Map.entry(Id.minecraft("haste"), new Rgb(217, 192, 67)));
  private final Map<UUID, Map<Id, Integer>> started = new ConcurrentHashMap<>();

  public UmbralRefill(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().refillMillisByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    EffectInstance effect = e.newEffect();
    boolean potion = e.cause() == EntityPotionEffectEvent.Cause.POTION_DRINK
        || e.cause() == EntityPotionEffectEvent.Cause.POTION_SPLASH
        || e.cause() == EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD;
    if (effect == null || !potion || effect.isInfinite() || !beneficial(effect.type())) {
      return;
    }
    started.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>()).put(effect.type(), effect.durationTicks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = StealthKit.crouchedKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0 || !started.containsKey(killer.uuid())) {
      return;
    }
    fire(killer, null, e.entity().location().add(0, 0.8D, 0), Mutations.farmed(killer, e.entity()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    started.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Map<Id, Integer> starts = started.get(player.uuid());
    if (starts == null) {
      return Outcome.MISSED;
    }
    int refill = (int) (byLevel(getConfig().refillMillisByLevel, use.level()) / 50L);
    List<EffectInstance> topped = new ArrayList<>();
    for (Map.Entry<Id, Integer> start : starts.entrySet()) {
      EffectInstance current = player.effect(start.getKey());
      if (current == null || current.isInfinite()) {
        continue;
      }
      int duration = Math.min(start.getValue(), current.durationTicks() + refill);
      if (duration > current.durationTicks()) {
        topped.add(EffectInstance.of(current.type(), duration, current.amplifier())
            .withParticles(current.particles()).withIcon(current.icon()));
      }
    }
    starts.keySet().removeIf((Id type) -> !player.hasEffect(type));
    if (topped.isEmpty()) {
      return Outcome.MISSED;
    }
    for (EffectInstance effect : topped) {
      player.addEffect(effect);
    }
    boolean first = true;
    for (EffectInstance effect : topped) {
      Consumer<FxEmitter> fallback = first ? (FxEmitter fx) -> fx.burst(Particles.WITCH, 6, 0.3D) : (FxEmitter fx) -> {
      };
      StealthKit.drawIn(use, "umbral_refill", tint(effect.type()), fallback);
      first = false;
    }
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    started.clear();
    super.unregister();
  }

  private static Rgb tint(Id effect) {
    return TINTS.getOrDefault(effect, BREWING);
  }

  private static boolean beneficial(Id effect) {
    return AdaptApi.platform().host().registries().effectCategory(effect) == EffectCategory.BENEFICIAL;
  }

  @ConfigDescription("A crouched kill tops up the good potion effects you have active.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time added to each good potion effect per crouched kill at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep potions running longer.")
    long[] refillMillisByLevel = {5_000L, 8_000L, 12_000L};
  }
}
