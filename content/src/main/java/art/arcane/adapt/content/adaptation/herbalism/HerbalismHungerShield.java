package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.ObjDoubleConsumer;

/**
 * Hungry Shield's absorption: part of a hit is paid from food and saturation instead of health, never taking food under
 * {@link #MIN_FOOD}. Damage over time is charged at most once per interval.
 */
public final class HerbalismHungerShield {
  public static final int MIN_FOOD = 6;
  private static final double RESERVE = 8D;
  private static final double FULL_SHARE = 1D;
  private static final List<AbsorbHook> ABSORB_HOOKS = new CopyOnWriteArrayList<>();
  private static final List<ShareHook> SHARE_HOOKS = new CopyOnWriteArrayList<>();
  private static final List<CostHook> COST_HOOKS = new CopyOnWriteArrayList<>();

  private final Adaptation<?> owner;
  private final Cooldowns shieldBreakCooldown;
  private final Cooldowns absorbFxCooldown;
  private final Cooldowns dotChargeCooldown;
  private final ObjDoubleConsumer<PlayerRef> onAbsorbed;
  private final Set<UUID> starved = ConcurrentHashMap.newKeySet();

  /** Observes the shield: each absorb, the per-food rate, and the moment absorption stops at the food floor. */
  @FunctionalInterface
  public interface AbsorbHook {
    /** Runs after an absorb drained food: {@code absorbed} of the {@code incoming} damage was paid from hunger. */
    void absorbed(PlayerRef player, EntityDamageEvent hit, double absorbed, double incoming);

    /** Runs once when absorption stops because food and saturation reached {@link #MIN_FOOD}. */
    default void stopped(PlayerRef player) {
    }

    /** Damage one food point absorbs for this hit; return {@code base} to leave it. Bonuses from all hooks add up. */
    default double perFood(PlayerRef player, EntityDamageEvent hit, double base) {
      return base;
    }
  }

  /** Adjusts Iron Stomach's share of a hit. */
  @FunctionalInterface
  public interface ShareHook {
    /** The share this provider wants given {@code base}; 1 or more is a full override. */
    double share(PlayerRef player, EntityDamageEvent hit, double base);
  }

  /** Pays damage from another bank once food sits at the floor. Never asked for hits from players. */
  @FunctionalInterface
  public interface CostHook {
    /** Returns the damage it paid of {@code unpaid}. */
    double pay(PlayerRef player, EntityDamageEvent hit, double unpaid);
  }

  /** {@code onAbsorbed} receives the damage taken from hunger. */
  public HerbalismHungerShield(Adaptation<?> owner, Cooldowns shieldBreakCooldown, Cooldowns absorbFxCooldown,
                               Cooldowns dotChargeCooldown, ObjDoubleConsumer<PlayerRef> onAbsorbed) {
    this.owner = owner;
    this.shieldBreakCooldown = shieldBreakCooldown;
    this.absorbFxCooldown = absorbFxCooldown;
    this.dotChargeCooldown = dotChargeCooldown;
    this.onAbsorbed = onAbsorbed;
  }

  public static Subscription onAbsorb(AbsorbHook hook) {
    ABSORB_HOOKS.add(hook);
    return () -> ABSORB_HOOKS.remove(hook);
  }

  public static Subscription onShare(ShareHook hook) {
    SHARE_HOOKS.add(hook);
    return () -> SHARE_HOOKS.remove(hook);
  }

  public static Subscription onCost(CostHook hook) {
    COST_HOOKS.add(hook);
    return () -> COST_HOOKS.remove(hook);
  }

  /**
   * The share of {@code hit} paid from hunger after every {@link ShareHook}: their bonuses over {@code base} add up and
   * clamp at {@code cap}, unless one asks for a full share, which wins.
   */
  public static double shareFor(PlayerRef player, EntityDamageEvent hit, double base, double cap) {
    double bonus = 0D;
    for (ShareHook hook : SHARE_HOOKS) {
      double wanted = hook.share(player, hit, base);
      if (!Double.isFinite(wanted)) {
        continue;
      }
      if (wanted >= FULL_SHARE) {
        return FULL_SHARE;
      }
      bonus += wanted - base;
    }
    return Math.max(0D, Math.min(cap, base + bonus));
  }

  /** Absorbs part of the hit; {@code keepReserve} refuses any absorption that leaves under 8 food and saturation. */
  public void absorb(PlayerRef p, EntityDamageEvent e, double effectiveness, boolean keepReserve, long dotChargeIntervalMs) {
    charge(p, e, effectiveness, MIN_FOOD, keepReserve, dotChargeIntervalMs, true);
  }

  /**
   * Absorbs part of a hit on someone else, such as a pet, paid from {@code payer}'s food and saturation down to
   * {@code foodFloor}, sharing the payer's damage over time interval; the damage absorbed.
   */
  public double absorbFor(PlayerRef payer, EntityDamageEvent hit, double share, int foodFloor, long dotChargeIntervalMs) {
    return charge(payer, hit, share, Math.max(MIN_FOOD, foodFloor), false, dotChargeIntervalMs, false);
  }

  private double charge(PlayerRef p, EntityDamageEvent e, double effectiveness, int floor, boolean keepReserve,
                        long dotChargeIntervalMs, boolean ownHit) {
    boolean overTime = isDamageOverTime(e.cause());
    if (overTime && !dotChargeCooldown.isReady(p.uuid(), dotChargeIntervalMs)) {
      return 0D;
    }

    double incoming = e.damage();
    double perFood = perFood(p, e);
    double available = p.foodLevel() + p.saturation();
    double absorbed = absorbedDamage(incoming, effectiveness, floor + ((available - floor) * perFood), floor);
    double food = absorbed / perFood;
    if (absorbed <= 0) {
      if (available <= floor && starved.add(p.uuid())) {
        for (AbsorbHook hook : ABSORB_HOOKS) {
          hook.stopped(p);
        }
      }
      double paidElsewhere = available <= floor ? payElsewhere(p, e, incoming * effectiveness) : 0D;
      if (paidElsewhere > 0D) {
        e.setDamage(Math.max(0D, incoming - paidElsewhere));
        return 0D;
      }
      if (ownHit) {
        shieldBreak(p, incoming);
      }
      return 0D;
    }

    if (keepReserve && available - food < RESERVE) {
      return 0D;
    }
    PlayerProfile profile = AdaptApi.players().find(p).orElse(null);
    if (profile == null || !owner.payHungerCost(p, "hunger", (int) Math.ceil(food), () -> {
      profile.chargeFood(food);
      return true;
    })) {
      if (ownHit) {
        shieldBreak(p, incoming);
      }
      return 0D;
    }

    starved.remove(p.uuid());
    if (overTime) {
      dotChargeCooldown.mark(p.uuid());
    }

    double paidElsewhere = absorbed < incoming * effectiveness
        ? payElsewhere(p, e, (incoming * effectiveness) - absorbed) : 0D;
    e.setDamage(Math.max(0D, incoming - absorbed - paidElsewhere));
    onAbsorbed.accept(p, absorbed);
    for (AbsorbHook hook : ABSORB_HOOKS) {
      hook.absorbed(p, e, absorbed, incoming);
    }

    if (absorbFxCooldown.isReady(p.uuid(), 500L)) {
      absorbFxCooldown.mark(p.uuid());
      int intensity = (int) Math.max(3, Math.min(12, Math.ceil(absorbed)));
      double ringRadius = Math.min(1.6D, 0.7D + (absorbed * 0.08D));
      HerbalismHungryShield.absorbFx(owner, p, ringRadius, intensity);
    }
    return absorbed;
  }

  private static double perFood(PlayerRef p, EntityDamageEvent e) {
    double bonus = 0D;
    for (AbsorbHook hook : ABSORB_HOOKS) {
      double rate = hook.perFood(p, e, 1D);
      if (Double.isFinite(rate)) {
        bonus += rate - 1D;
      }
    }
    return Math.max(1D, 1D + bonus);
  }

  /** Asks the cost hooks to cover {@code unpaid}; hits from players are never paid elsewhere. */
  private static double payElsewhere(PlayerRef p, EntityDamageEvent e, double unpaid) {
    if (unpaid <= 0D || COST_HOOKS.isEmpty() || fromPlayer(e)) {
      return 0D;
    }
    double paid = 0D;
    for (CostHook hook : COST_HOOKS) {
      if (paid >= unpaid) {
        break;
      }
      double share = hook.pay(p, e, unpaid - paid);
      if (Double.isFinite(share) && share > 0D) {
        paid += Math.min(share, unpaid - paid);
      }
    }
    return paid;
  }

  private static boolean fromPlayer(EntityDamageEvent e) {
    return e instanceof EntityDamageByEntityEvent hit
        && (hit.causingEntity() instanceof PlayerRef || hit.damager() instanceof PlayerRef);
  }

  private void shieldBreak(PlayerRef p, double damage) {
    if (damage <= 2 || !shieldBreakCooldown.isReady(p.uuid(), 1500L)) {
      return;
    }

    shieldBreakCooldown.mark(p.uuid());
    HerbalismHungryShield.shieldBreakFx(owner, p);
  }

  static double absorbedDamage(double damage, double effectiveness, double availableFood, int minFood) {
    if (!Double.isFinite(damage)
        || !Double.isFinite(effectiveness)
        || !Double.isFinite(availableFood)
        || damage <= 0D
        || effectiveness <= 0D) {
      return 0D;
    }

    return Math.min(damage * effectiveness, Math.max(0D, availableFood - minFood));
  }

  static boolean isDamageOverTime(DamageCause cause) {
    if (cause == null) {
      return false;
    }

    return switch (cause) {
      case FIRE, FIRE_TICK, LAVA, CAMPFIRE, HOT_FLOOR, POISON, WITHER, DROWNING, FREEZE -> true;
      default -> false;
    };
  }
}
