package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per player, the effects that came from a potion drunk, splashed or breathed from a lingering cloud, with the level
 * and length the potion gave. A newer potion of the same type replaces the entry and removing the effect drops it;
 * adaptation, beacon, food and golden apple effects never enter.
 */
public final class PotionRecord {
  private static final Map<UUID, Map<Id, Entry>> GIVEN = new ConcurrentHashMap<>();

  private PotionRecord() {
  }

  /** The level and length a potion gave. */
  public record Entry(int amplifier, int givenTicks) {
  }

  /** What a potion gave {@code player} of {@code effect}, or null when that effect did not come from a potion. */
  public static @Nullable Entry given(PlayerRef player, Id effect) {
    Map<Id, Entry> given = GIVEN.get(player.uuid());
    return given == null ? null : given.get(effect);
  }

  static void record(PlayerRef player, List<EffectInstance> effects, double intensity) {
    for (EffectInstance effect : effects) {
      if (Brews.instant(effect.type())) {
        continue;
      }
      int ticks = effect.isInfinite() ? effect.durationTicks() : (int) Math.round(effect.durationTicks() * intensity);
      if (ticks > 0 || effect.isInfinite()) {
        GIVEN.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>())
            .put(effect.type(), new Entry(effect.amplifier(), ticks));
      }
    }
  }

  static void drop(UUID player, Id effect) {
    Map<Id, Entry> given = GIVEN.get(player);
    if (given != null) {
      given.remove(effect);
      if (given.isEmpty()) {
        GIVEN.remove(player);
      }
    }
  }

  static void forget(UUID player) {
    GIVEN.remove(player);
  }

  static void clear() {
    GIVEN.clear();
  }

  /** Records drinks, splashes and cloud rounds and drops removed effects; registered once for the whole skill. */
  public static final class Listener {
    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerItemConsumeEvent e) {
      if (!e.isCancelled()) {
        record(e.player(), Brews.effects(e.item()), 1D);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PotionSplashEvent e) {
      if (e.isCancelled()) {
        return;
      }
      for (Map.Entry<LivingRef, Double> hit : e.affected().entrySet()) {
        if (hit.getKey() instanceof PlayerRef player && hit.getValue() > 0D) {
          record(player, e.effects(), hit.getValue());
        }
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(AreaEffectCloudApplyEvent e) {
      if (e.isCancelled()) {
        return;
      }
      List<EffectInstance> effects = BrewHits.cloudEffects(e);
      for (LivingRef target : e.affected()) {
        if (target instanceof PlayerRef player) {
          record(player, effects, 1D);
        }
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityPotionEffectEvent e) {
      if (!e.isCancelled() && (e.action() == EntityPotionEffectEvent.Action.REMOVED
          || e.action() == EntityPotionEffectEvent.Action.CLEARED)) {
        drop(e.entity().uuid(), e.modifiedType());
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerQuitEvent e) {
      forget(e.player().uuid());
    }

    @Handle
    public void on(AdaptStoppingEvent e) {
      clear();
    }
  }
}
