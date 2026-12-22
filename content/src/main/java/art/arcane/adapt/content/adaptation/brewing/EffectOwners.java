package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who applied each harmful effect running on a creature, and how many hand-offs it took to get there (0 for a direct
 * splash, cloud or arrow). An own splash or cloud records itself; other paths call {@link #record}. An entry is
 * dropped when the effect ends or the creature dies. The listener also empties {@link EffectCredit} on death.
 */
public final class EffectOwners {
  private static final Map<UUID, Map<Id, Owner>> OWNERS = new ConcurrentHashMap<>();

  private EffectOwners() {
  }

  private record Owner(UUID owner, int chain) {
  }

  /** The player who applied {@code effect} running on {@code target}, or null. */
  public static @Nullable UUID owner(LivingRef target, Id effect) {
    Owner owner = entry(target, effect);
    return owner == null ? null : owner.owner();
  }

  /** The hand-offs behind {@code effect} on {@code target}, or -1 when nobody owns it. */
  public static int chain(LivingRef target, Id effect) {
    Owner owner = entry(target, effect);
    return owner == null ? -1 : owner.chain();
  }

  /** Records {@code owner} as the one who applied {@code effect} to {@code target}, {@code chain} hand-offs deep. */
  public static void record(LivingRef target, Id effect, UUID owner, int chain) {
    if (target.uuid().equals(owner)) {
      return;
    }
    OWNERS.computeIfAbsent(target.uuid(), (UUID ignored) -> new ConcurrentHashMap<>())
        .put(effect, new Owner(owner, Math.max(0, chain)));
  }

  private static @Nullable Owner entry(LivingRef target, Id effect) {
    Map<Id, Owner> owners = OWNERS.get(target.uuid());
    Owner owner = owners == null ? null : owners.get(effect);
    if (owner != null && target.effect(effect) == null) {
      drop(target.uuid(), effect);
      return null;
    }
    return owner;
  }

  static void drop(UUID target, Id effect) {
    Map<Id, Owner> owners = OWNERS.get(target);
    if (owners != null) {
      owners.remove(effect);
      if (owners.isEmpty()) {
        OWNERS.remove(target);
      }
    }
  }

  static void clear() {
    OWNERS.clear();
  }

  private static void recordHarmful(LivingRef target, List<EffectInstance> effects, UUID owner) {
    for (EffectInstance effect : effects) {
      if (Brews.harmful(effect.type()) && !Brews.instant(effect.type())) {
        record(target, effect.type(), owner, 0);
      }
    }
  }

  /** Records own splashes and cloud rounds and drops ended effects; registered once for the whole skill. */
  public static final class Listener {
    @Handle(priority = EventPriority.MONITOR)
    public void on(PotionSplashEvent e) {
      if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower)) {
        return;
      }
      for (Map.Entry<LivingRef, Double> hit : e.affected().entrySet()) {
        if (hit.getValue() > 0D) {
          recordHarmful(hit.getKey(), e.effects(), thrower.uuid());
        }
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(AreaEffectCloudApplyEvent e) {
      if (e.isCancelled() || !(e.source() instanceof PlayerRef thrower)) {
        return;
      }
      List<EffectInstance> effects = BrewHits.cloudEffects(e);
      for (LivingRef target : e.affected()) {
        recordHarmful(target, effects, thrower.uuid());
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
    public void on(EntityDeathEvent e) {
      OWNERS.remove(e.entity().uuid());
      EffectCredit.forget(e.entity().uuid());
    }

    @Handle
    public void on(AdaptStoppingEvent e) {
      clear();
      EffectCredit.clear();
    }
  }
}
