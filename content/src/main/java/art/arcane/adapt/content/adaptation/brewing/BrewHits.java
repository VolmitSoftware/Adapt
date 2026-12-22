package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which creatures a player's own brews reached: the harmful targets of one splash or cloud, and the last time each
 * thrower's splash, cloud or dose reached a creature with the harmful effects it left there.
 */
public final class BrewHits {
  /** How long a hit that left no harmful effect still running is remembered. */
  static final long MEMORY_TICKS = 600L;
  private static final Map<UUID, Map<UUID, Hit>> HITS = new ConcurrentHashMap<>();

  private BrewHits() {
  }

  /** When a thrower's brew last reached a creature, and the tick each harmful effect it applied ends. */
  public record Hit(long at, Map<Id, Long> harmfulUntil) {
    public Hit {
      harmfulUntil = Map.copyOf(harmfulUntil);
    }
  }

  /**
   * Creatures a stamped splash gave at least one harmful effect, never the thrower nor anything {@code gate} refuses
   * them; empty for a potion its thrower did not brew.
   */
  public static List<LivingRef> harmfulHits(Adaptation<?> gate, PotionSplashEvent e) {
    PlayerRef thrower = Brews.brewerThrew(e.potion(), e.item());
    if (e.isCancelled() || thrower == null || !Brews.anyHarmful(e.effects())) {
      return List.of();
    }
    List<LivingRef> hits = new ArrayList<>();
    for (Map.Entry<LivingRef, Double> entry : e.affected().entrySet()) {
      if (entry.getValue() > 0D && harmable(gate, thrower, entry.getKey())) {
        hits.add(entry.getKey());
      }
    }
    return hits;
  }

  /** {@link #harmfulHits(Adaptation, PotionSplashEvent)} for one round of a stamped lingering cloud. */
  public static List<LivingRef> harmfulHits(Adaptation<?> gate, AreaEffectCloudApplyEvent e) {
    PlayerRef thrower = cloudThrower(e);
    if (e.isCancelled() || thrower == null || !Brews.anyHarmful(cloudEffects(e))) {
      return List.of();
    }
    List<LivingRef> hits = new ArrayList<>();
    for (LivingRef target : e.affected()) {
      if (harmable(gate, thrower, target)) {
        hits.add(target);
      }
    }
    return hits;
  }

  /** The last time {@code thrower}'s brewed splash, cloud or dose reached {@code target}, or null. */
  public static @Nullable Hit lastHit(LivingRef target, UUID thrower) {
    Map<UUID, Hit> byThrower = HITS.get(target.uuid());
    if (byThrower == null) {
      return null;
    }
    Hit hit = byThrower.get(thrower);
    if (hit != null && expired(hit, AdaptApi.clock().tick())) {
      byThrower.remove(thrower);
      if (byThrower.isEmpty()) {
        HITS.remove(target.uuid());
      }
      return null;
    }
    return hit;
  }

  /** Records that {@code thrower}'s brew reached {@code target} with {@code applied}, at full length. */
  public static void record(PlayerRef thrower, LivingRef target, List<EffectInstance> applied) {
    record(thrower.uuid(), target, applied, 1D);
  }

  static void record(UUID thrower, LivingRef target, List<EffectInstance> applied, double intensity) {
    if (target.uuid().equals(thrower)) {
      return;
    }
    long now = AdaptApi.clock().tick();
    Map<Id, Long> harmful = new HashMap<>();
    for (EffectInstance effect : applied) {
      if (Brews.harmful(effect.type()) && !Brews.instant(effect.type())) {
        long length = effect.isInfinite() ? Long.MAX_VALUE - now : Math.round(effect.durationTicks() * intensity);
        harmful.merge(effect.type(), now + length, Math::max);
      }
    }
    Map<UUID, Hit> byThrower = HITS.computeIfAbsent(target.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    byThrower.values().removeIf((Hit hit) -> expired(hit, now));
    byThrower.put(thrower, new Hit(now, harmful));
  }

  static void forget(UUID target) {
    HITS.remove(target);
  }

  static void clear() {
    HITS.clear();
  }

  private static boolean expired(Hit hit, long now) {
    if (now - hit.at() <= MEMORY_TICKS) {
      return false;
    }
    for (long until : hit.harmfulUntil().values()) {
      if (until > now) {
        return false;
      }
    }
    return true;
  }

  private static boolean harmable(Adaptation<?> gate, PlayerRef thrower, LivingRef target) {
    return !target.uuid().equals(thrower.uuid()) && gate.canDamageTarget(thrower, target);
  }

  private static @Nullable PlayerRef cloudThrower(AreaEffectCloudApplyEvent e) {
    UUID brewer = Brews.cloudBrewer(e.cloud());
    if (brewer == null || !(e.source() instanceof PlayerRef thrower) || !thrower.uuid().equals(brewer)) {
      return null;
    }
    return thrower;
  }

  static List<EffectInstance> cloudEffects(AreaEffectCloudApplyEvent e) {
    List<EffectInstance> effects = new ArrayList<>(e.customEffects());
    if (e.basePotion() != null) {
      for (EffectInstance base : AdaptApi.platform().host().registries().potionEffects(e.basePotion())) {
        if (effects.stream().noneMatch((EffectInstance custom) -> custom.type().equals(base.type()))) {
          effects.add(base);
        }
      }
    }
    return effects;
  }

  /** Records every stamped splash and cloud round; registered once for the whole skill. */
  public static final class Listener {
    @Handle(priority = EventPriority.MONITOR)
    public void on(PotionSplashEvent e) {
      PlayerRef thrower = Brews.brewerThrew(e.potion(), e.item());
      if (e.isCancelled() || thrower == null) {
        return;
      }
      for (Map.Entry<LivingRef, Double> entry : e.affected().entrySet()) {
        if (entry.getValue() > 0D) {
          record(thrower.uuid(), entry.getKey(), e.effects(), entry.getValue());
        }
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(AreaEffectCloudApplyEvent e) {
      PlayerRef thrower = cloudThrower(e);
      if (e.isCancelled() || thrower == null) {
        return;
      }
      List<EffectInstance> effects = cloudEffects(e);
      for (LivingRef target : e.affected()) {
        record(thrower.uuid(), target, effects, 1D);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityDeathEvent e) {
      forget(e.entity().uuid());
    }

    @Handle
    public void on(AdaptStoppingEvent e) {
      clear();
    }
  }
}
