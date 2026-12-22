package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.FoodLevelChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Chronos, third ability: the health damage a hit still deals after Iron Stomach's share lands over
 * a few seconds instead of at once, and every food point gained meanwhile pays one point of it off. The pending pool
 * is capped; what does not fit lands at once.
 */
public final class DeferredWounds extends PairAbility<DeferredWounds.Config> {
  static final String CUE = "deferred_wounds";
  static final String PAID_CUE = "deferred_wounds_paid";
  private static final Id GENERIC = Id.minecraft("generic");
  private static final Id CHIME = Id.minecraft("block.amethyst_block.chime");
  private static final Id EAT = Id.minecraft("entity.generic.eat");
  private static final double EPSILON = 1.0E-6D;

  private final Map<UUID, Pool> pools = playerState();
  private final Set<UUID> landing = ConcurrentHashMap.newKeySet();
  private Subscription absorb = Subscription.NONE;
  private Subscription share = Subscription.NONE;
  private Subscription rewind = Subscription.NONE;

  public DeferredWounds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_beef"));
    requires(IronStomach.ID, SecondChance.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().spreadTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().poolCapByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    absorb = HerbalismHungerShield.onAbsorb(
        (PlayerRef player, EntityDamageEvent hit, double absorbed, double incoming) -> defer(player, hit));
    share = HerbalismHungerShield.onShare(
        (PlayerRef player, EntityDamageEvent hit, double base) -> landing.contains(player.uuid()) ? 0D : base);
    SecondChance chance = PairAbility.owned(SecondChance.ID, SecondChance.class);
    if (chance != null) {
      rewind = chance.observe((PlayerRef player, SecondChance.Return path, boolean landed) -> {
        if (path.deathSave()) {
          clear(player);
        }
      });
    }
  }

  @Override
  public void unregister() {
    absorb.cancel();
    share.cancel();
    rewind.cancel();
    for (Pool pool : pools.values()) {
      pool.end();
    }
    pools.clear();
    landing.clear();
    super.unregister();
  }

  private void defer(PlayerRef player, EntityDamageEvent hit) {
    if (landing.contains(player.uuid()) || hit.isCancelled() || hit.damage() <= 0D
        || !player.uuid().equals(hit.entity().uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent hit = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    if (hit == null) {
      return Outcome.MISSED;
    }
    Config config = getConfig();
    double cap = byLevel(config.poolCapByLevel, use.level());
    Pool pool = pools.computeIfAbsent(player.uuid(), (UUID ignored) -> new Pool(player.foodLevel()));
    double room = Math.max(0D, cap - pool.total());
    double moved = Math.min(room, hit.damage());
    if (moved <= EPSILON) {
      return Outcome.MISSED;
    }
    hit.setDamage(hit.damage() - moved);
    int slices = Math.max(1, byLevel(config.spreadTicksByLevel, use.level()) / Math.max(1, config.sliceTicks));
    pool.wounds.addLast(new Wound(moved, slices, source(hit)));
    addStat(player, "herbalism.deferred-wounds.deferred", moved);
    show(player, pool, cap);
    if (!pool.ticking) {
      pool.ticking = true;
      schedule(player, pool);
    }
    return Outcome.QUIET;
  }

  private static @Nullable UUID source(EntityDamageEvent hit) {
    if (!(hit instanceof EntityDamageByEntityEvent byEntity)) {
      return null;
    }
    EntityRef cause = byEntity.causingEntity() != null ? byEntity.causingEntity() : byEntity.damager();
    return cause == null ? null : cause.uuid();
  }

  private void schedule(PlayerRef player, Pool pool) {
    AdaptApi.scheduler().runEntity(player, () -> tick(player, pool), getConfig().sliceTicks);
  }

  private void tick(PlayerRef player, Pool pool) {
    if (pools.get(player.uuid()) != pool) {
      return;
    }
    if (!player.isOnline() || player.isDead()) {
      clear(player);
      return;
    }
    payFromFood(player, pool, player.foodLevel());
    double slice = 0D;
    UUID source = null;
    for (Wound wound : pool.wounds) {
      double part = wound.remaining / Math.max(1, wound.slices);
      wound.remaining -= part;
      wound.slices--;
      slice += part;
      if (source == null) {
        source = wound.source;
      }
    }
    pool.wounds.removeIf((Wound wound) -> wound.slices <= 0 || wound.remaining <= EPSILON);
    if (slice > EPSILON) {
      land(player, slice, source);
    }
    if (pool.wounds.isEmpty()) {
      settle(player, pool);
      return;
    }
    show(player, pool, byLevel(getConfig().poolCapByLevel, Math.max(1, getActiveLevel(player))));
    schedule(player, pool);
  }

  /** The slice goes through the damage event, so a lethal one kills like a normal hit and Second Chance can save it. */
  private void land(PlayerRef player, double amount, @Nullable UUID sourceId) {
    EntityRef source = sourceId == null ? null : AdaptApi.platform().host().entity(sourceId);
    landing.add(player.uuid());
    try {
      PeriodicDamage.pulse(player, () -> player.damage(amount, GENERIC, source));
    } finally {
      landing.remove(player.uuid());
    }
    addStat(player, "herbalism.deferred-wounds.landed", amount);
  }

  /** Food gained since the last look pays pending damage point for point; the food used is spent. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(FoodLevelChangeEvent e) {
    Pool pool = pools.get(e.player().uuid());
    if (pool == null) {
      return;
    }
    int before = Math.min(pool.food, e.player().foodLevel());
    int spent = pay(e.player(), pool, e.foodLevel() - before);
    e.setFoodLevel(e.foodLevel() - spent);
    pool.food = e.foodLevel();
  }

  private void payFromFood(PlayerRef player, Pool pool, int food) {
    int spent = pay(player, pool, food - pool.food);
    if (spent > 0) {
      player.setFoodLevel(food - spent);
    }
    pool.food = player.foodLevel();
  }

  /** Cancels up to {@code gained} points from the oldest wounds first; the food points spent doing so. */
  private int pay(PlayerRef player, Pool pool, int gained) {
    double total = pool.total();
    if (gained <= 0 || total <= EPSILON) {
      return 0;
    }
    double cancel = Math.min(gained, total);
    double left = cancel;
    while (left > EPSILON && !pool.wounds.isEmpty()) {
      Wound oldest = pool.wounds.peekFirst();
      double part = Math.min(left, oldest.remaining);
      oldest.remaining -= part;
      left -= part;
      if (oldest.remaining <= EPSILON) {
        pool.wounds.pollFirst();
      }
    }
    int spent = (int) Math.ceil(cancel - EPSILON);
    addStat(player, "herbalism.deferred-wounds.paid", cancel);
    boolean cleared = pool.wounds.isEmpty();
    paidFx(player, spent, cleared);
    if (cleared) {
      settle(player, pool);
    }
    return spent;
  }

  /** Pending damage left on {@code player}, for tests and partner reads. */
  double pending(PlayerRef player) {
    Pool pool = pools.get(player.uuid());
    return pool == null ? 0D : pool.total();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    clear(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    clear(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    clear(e.player());
  }

  private void clear(PlayerRef player) {
    Pool pool = pools.get(player.uuid());
    if (pool != null) {
      pool.wounds.clear();
      settle(player, pool);
    }
  }

  private void settle(PlayerRef player, Pool pool) {
    pools.remove(player.uuid(), pool);
    pool.end();
    HudStatus.clear(player.uuid(), this, HudGlyph.CHARGES);
  }

  /** The owner's hourglass at the chest, filled as the pool nears its cap; a HUD meter for every tier. */
  private void show(PlayerRef player, Pool pool, double cap) {
    double fill = Math.max(0D, Math.min(1D, pool.total() / Math.max(1D, cap)));
    FxArgs args = FxArgs.builder().number("fill", fill).build();
    if (pool.glass == null) {
      pool.glass = Fx.attachOwn(this, player, new FxCue(HerbalismFidelity.cueId(CUE), args), FxKind.AESTHETIC);
    } else {
      pool.glass.update(args);
    }
    int pips = getConfig().meterPips;
    HudStatus.charges(player.uuid(), this, (int) Math.ceil(fill * pips), pips);
  }

  private void paidFx(PlayerRef player, int crumbs, boolean cleared) {
    FxArgs args = FxArgs.builder().integer("crumbs", crumbs).flag("cleared", cleared).build();
    HerbalismFidelity.cue(this, player, PAID_CUE, args, FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          fallback.particle(Particles.COMPOSTER, Math.max(1, Math.min(4, crumbs)), 0D, 1.3D, 0D, 0.2D, 0D)
              .sound(EAT, 0.35F, 1.2F);
          if (cleared) {
            fallback.sound(CHIME, 0.7F, 1.2F);
          }
        });
  }

  private static final class Wound {
    private double remaining;
    private int slices;
    private final @Nullable UUID source;

    private Wound(double remaining, int slices, @Nullable UUID source) {
      this.remaining = remaining;
      this.slices = slices;
      this.source = source;
    }
  }

  private static final class Pool {
    private final Deque<Wound> wounds = new ArrayDeque<>();
    private volatile int food;
    private volatile boolean ticking;
    private @Nullable FxAttach glass;

    private Pool(int food) {
      this.food = food;
    }

    private double total() {
      double total = 0D;
      for (Wound wound : wounds) {
        total += wound.remaining;
      }
      return total;
    }

    private void end() {
      FxAttach attached = glass;
      glass = null;
      if (attached != null) {
        attached.end();
      }
    }
  }

  @ConfigDescription("Damage that gets past Iron Stomach lands over a few seconds, and food you gain meanwhile cancels it point for point.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a deferred hit is spread over at levels 1, 2 and 3.", impact = "Higher values give more time to eat it away.")
    int[] spreadTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Most pending damage held at once at levels 1, 2 and 3; more lands at once.", impact = "Higher values defer bigger bursts.")
    double[] poolCapByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Ticks between landed slices.", impact = "Lower values land smaller slices more often.")
    int sliceTicks = 5;
    @ConfigDoc(value = "Pips of the HUD meter that shows the pending damage.", impact = "Higher values show it in finer steps.")
    int meterPips = 10;
  }
}
