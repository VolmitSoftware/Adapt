package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntToDoubleFunction;
import java.util.function.ObjDoubleConsumer;
import java.util.function.Predicate;

/**
 * Lifesteal on every damage source attributed to a player, capped per second. The heal is authorized and applied on
 * the attacker's thread; the per-second budgets belong to the owning adaptation.
 */
public final class TragoulSiphon {
  private static final Set<EntityDamageEvent> SKIPPED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

  private final Adaptation<?> owner;
  private final Map<UUID, Budget> budgets;
  private final IntToDoubleFunction healPercent;
  private final IntToDoubleFunction healCapPerSecond;
  private final ObjDoubleConsumer<PlayerRef> onHeal;
  private final @Nullable ObjDoubleConsumer<PlayerRef> onOverflow;
  private final Predicate<PlayerRef> overflows;
  private final Scale scale;
  private final AtomicBoolean acceptingWork = new AtomicBoolean(true);
  private final ThreadLocal<Boolean> healing = ThreadLocal.withInitial(() -> Boolean.FALSE);

  /** Multipliers on one hit's heal share and per-second cap, read on the victim's thread when the hit is captured. */
  @FunctionalInterface
  public interface Scale {
    Scale NONE = (PlayerRef attacker, LivingRef victim, boolean farmed) -> HitScale.ONE;

    HitScale scale(PlayerRef attacker, LivingRef victim, boolean farmed);
  }

  public record HitScale(double share, double cap) {
    public static final HitScale ONE = new HitScale(1D, 1D);
  }

  /** {@code onHeal} runs on the attacker's thread with the health each siphon restored. */
  public TragoulSiphon(Adaptation<?> owner, Map<UUID, Budget> budgets, IntToDoubleFunction healPercent,
                       IntToDoubleFunction healCapPerSecond, ObjDoubleConsumer<PlayerRef> onHeal) {
    this(owner, budgets, healPercent, healCapPerSecond, onHeal, null);
  }

  /**
   * As the main constructor; {@code onOverflow} also runs on the attacker's thread with the healing a siphon would have
   * given past full health, only for damage dealt to a natural mob or a player. Overflow counts against the cap.
   */
  public TragoulSiphon(Adaptation<?> owner, Map<UUID, Budget> budgets, IntToDoubleFunction healPercent,
                       IntToDoubleFunction healCapPerSecond, ObjDoubleConsumer<PlayerRef> onHeal,
                       @Nullable ObjDoubleConsumer<PlayerRef> onOverflow) {
    this(owner, budgets, healPercent, healCapPerSecond, onHeal, onOverflow, (PlayerRef ignored) -> true);
  }

  /** As above, with overflow only for players {@code overflows} accepts; it may be called on any thread. */
  public TragoulSiphon(Adaptation<?> owner, Map<UUID, Budget> budgets, IntToDoubleFunction healPercent,
                       IntToDoubleFunction healCapPerSecond, ObjDoubleConsumer<PlayerRef> onHeal,
                       @Nullable ObjDoubleConsumer<PlayerRef> onOverflow, Predicate<PlayerRef> overflows) {
    this(owner, budgets, healPercent, healCapPerSecond, onHeal, onOverflow, overflows, Scale.NONE);
  }

  /** As above, each captured hit's share and cap multiplied by what {@code scale} returns for it. */
  public TragoulSiphon(Adaptation<?> owner, Map<UUID, Budget> budgets, IntToDoubleFunction healPercent,
                       IntToDoubleFunction healCapPerSecond, ObjDoubleConsumer<PlayerRef> onHeal,
                       @Nullable ObjDoubleConsumer<PlayerRef> onOverflow, Predicate<PlayerRef> overflows, Scale scale) {
    this.scale = scale;
    this.owner = owner;
    this.budgets = budgets;
    this.healPercent = healPercent;
    this.healCapPerSecond = healCapPerSecond;
    this.onHeal = onHeal;
    this.onOverflow = onOverflow;
    this.overflows = overflows;
  }

  /** Queues a siphon for the attributed attacker of {@code event}; call from a MONITOR handler. */
  public void capture(EntityDamageEvent event) {
    if (!acceptingWork.get() || AbilityDamage.dealing() || SKIPPED.contains(event) || event.finalDamage() <= 0D
        || !(event.entity() instanceof LivingRef victim) || victim.has(EntityTrait.ARMOR_STAND)) {
      return;
    }

    PlayerRef attacker = resolveDamageOwner(event);
    if (attacker == null || attacker.uuid().equals(victim.uuid())
        || owner.ownerLevel(attacker.uuid()) <= 0) {
      return;
    }

    double acceptedDamage = acceptedDamage(event.finalDamage(), victim.health(), victim.absorption());
    if (acceptedDamage <= 0D) {
      return;
    }
    boolean farmed = Mutations.farmed(attacker, victim);
    DamageSnapshot snapshot = new DamageSnapshot(victim.location(), victim instanceof PlayerRef,
        owner.isProtectedFriendly(attacker, victim), acceptedDamage,
        onOverflow != null && overflows.test(attacker) && !farmed, scale.scale(attacker, victim, farmed));
    AdaptApi.scheduler().runEntity(attacker, () -> apply(attacker, snapshot));
  }

  /** Marks a hit so no siphon captures it, for damage another heal has already paid out on. */
  public static void skip(EntityDamageEvent event) {
    SKIPPED.add(event);
  }

  /** True on this thread while this siphon is setting a player's health. */
  public boolean healing() {
    return healing.get();
  }

  /**
   * Heals {@code player} up to {@code amount} at once, on the player's thread, inside the same per-second cap captured
   * hits share unless {@code ignoreCap}. With {@code overflow} the part past full health that still fits the cap goes
   * to the overflow consumer. Returns the health restored.
   */
  public double grant(PlayerRef player, double amount, boolean ignoreCap, boolean overflow) {
    if (!acceptingWork.get() || !(amount > 0D) || !Double.isFinite(amount) || !player.isOnline() || player.isDead()) {
      return 0D;
    }
    int level = owner.getActiveLevel(player);
    if (level <= 0) {
      return 0D;
    }
    Budget budget = budget(player, System.currentTimeMillis());
    double allowed = ignoreCap ? amount : Math.min(amount, healCapPerSecond.applyAsDouble(level) - budget.healed);
    if (allowed <= 0D) {
      notifyCapped(player, budget);
      return 0D;
    }
    double currentHealth = player.health();
    double healed = Math.max(0D, Math.min(allowed, maximumHealth(player) - currentHealth));
    double spill = overflow && onOverflow != null ? allowed - healed : 0D;
    if (!ignoreCap) {
      budget.healed += healed + spill;
    }
    if (healed > 0D) {
      setHealth(player, currentHealth + healed);
      onHeal.accept(player, healed);
    }
    if (spill > 0D) {
      onOverflow.accept(player, spill);
    }
    return healed;
  }

  public void stop() {
    acceptingWork.set(false);
    budgets.clear();
  }

  private Budget budget(PlayerRef player, long now) {
    Budget budget = budgets.computeIfAbsent(player.uuid(), (UUID ignored) -> new Budget());
    if (now - budget.windowStart >= 1000L) {
      budget.windowStart = now;
      budget.healed = 0D;
      budget.capNotified = false;
    }
    return budget;
  }

  private void setHealth(PlayerRef player, double health) {
    healing.set(Boolean.TRUE);
    try {
      player.setHealth(health);
    } finally {
      healing.set(Boolean.FALSE);
    }
  }

  private static double maximumHealth(PlayerRef player) {
    double attributeMaximum = player.attributeValue(Attributes.MAX_HEALTH);
    return Double.isNaN(attributeMaximum) ? 20D : attributeMaximum;
  }

  private void apply(PlayerRef attacker, DamageSnapshot damage) {
    if (!acceptingWork.get() || !attacker.isOnline() || damage.protectedFriendly()
        || !attacker.world().equals(damage.location().world())) {
      return;
    }

    int level = owner.getActiveLevel(attacker);
    if (level <= 0 || !canAffect(attacker, damage)) {
      return;
    }

    Budget budget = budget(attacker, System.currentTimeMillis());
    double remaining = (healCapPerSecond.applyAsDouble(level) * damage.scale().cap()) - budget.healed;
    if (remaining <= 0D) {
      notifyCapped(attacker, budget);
      return;
    }

    double currentHealth = attacker.health();
    double share = healPercent.applyAsDouble(level) * damage.scale().share();
    double healed = healAmount(damage.finalDamage(), share, remaining, maximumHealth(attacker) - currentHealth);
    double overflow = !damage.natural() ? 0D
        : healAmount(damage.finalDamage(), share, remaining, Double.MAX_VALUE) - healed;
    if (healed <= 0D && overflow <= 0D) {
      return;
    }

    budget.healed += healed + Math.max(0D, overflow);
    if (healed > 0D) {
      setHealth(attacker, currentHealth + healed);
      TragoulSoulSiphon.siphonFx(owner, attacker, damage.location());
      onHeal.accept(attacker, healed);
    }
    if (overflow > 0D) {
      onOverflow.accept(attacker, overflow);
    }
  }

  private boolean canAffect(PlayerRef attacker, DamageSnapshot damage) {
    return damage.player() ? owner.canPVP(attacker, damage.location()) : owner.canPVE(attacker, damage.location());
  }

  private void notifyCapped(PlayerRef attacker, Budget budget) {
    if (budget.capNotified) {
      return;
    }
    budget.capNotified = true;
    TragoulSoulSiphon.cappedFx(owner, attacker);
  }

  public static PlayerRef resolveDamageOwner(EntityDamageEvent event) {
    if (!(event instanceof EntityDamageByEntityEvent damage)) {
      return null;
    }
    PlayerRef source = resolveDamageOwner(damage.causingEntity(), damage.damager());
    if (source != null) {
      return source;
    }
    return resolveDamageOwner(damage.damager());
  }

  static PlayerRef resolveDamageOwner(EntityRef causingEntity, EntityRef directEntity) {
    if (causingEntity instanceof PlayerRef player) {
      return player;
    }
    return directEntity instanceof PlayerRef player ? player : null;
  }

  static PlayerRef resolveDamageOwner(EntityRef source) {
    if (source instanceof PlayerRef player) {
      return player;
    }
    if (source instanceof ProjectileRef projectile) {
      return projectile.shooter() instanceof PlayerRef player ? player : null;
    }
    if (source != null && source.responsibleEntity() instanceof PlayerRef player) {
      return player;
    }
    return null;
  }

  static double healAmount(double finalDamage, double healPercent, double remainingCap, double missingHealth) {
    if (!Double.isFinite(finalDamage) || !Double.isFinite(healPercent)
        || !Double.isFinite(remainingCap) || !Double.isFinite(missingHealth)) {
      return 0D;
    }
    return Math.max(0D, Math.min(Math.min(finalDamage * Math.max(0D, healPercent), remainingCap), missingHealth));
  }

  static double acceptedDamage(double finalDamage, double health, double absorption) {
    if (!Double.isFinite(finalDamage) || !Double.isFinite(health) || !Double.isFinite(absorption)) {
      return 0D;
    }
    return Math.max(0D, Math.min(finalDamage, Math.max(0D, health) + Math.max(0D, absorption)));
  }

  /** Health siphoned in the current one-second window. */
  public static final class Budget {
    private long windowStart;
    private double healed;
    private boolean capNotified;
  }

  private record DamageSnapshot(Loc location, boolean player, boolean protectedFriendly, double finalDamage, boolean natural,
                                HitScale scale) {
  }
}
