package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingCounterGuard;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.blocking.GuardRaise;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.ToDoubleBiFunction;

/**
 * A Blocking ability that answers a shield move as it happens: a hit the raised shield stopped, a parry, a Bulwark
 * Bash, a counter, or an Interpose.
 *
 * <p>A player who mutated Blocking reads 0 on the originals its upgrades stand in for (Perfect Guard, Counter Guard,
 * Mirror Block, Interpose, Bastion Stance, Shield Wall, Tempered Guard), so their code never runs for anyone who
 * holds one of these abilities. This kit carries small copies of their rules instead: Perfect Guard's timed raise,
 * Counter Guard's stacks and strike, Interpose's cover of a wounded ally and Bastion Stance's sneak-block. Several
 * abilities of one player share one copy: one stack per blocked hit, one counter per parry, one cover per hit.
 */
public abstract class ShieldAbility<C extends PairAbility.Config> extends PairAbility<C> {
  /** Perfect Guard's window at its middle level, from raising the shield to the hit, in milliseconds. */
  public static final long PARRY_WINDOW_MILLIS = 300L;
  private static final double FACING = 0.15D;
  private static final int PARRY_HITSTOP_TICKS = 3;
  private static final double BASH_SHOCK_RADIUS = 3.0D;
  private static final Set<ShieldAbility<?>> WIDENERS = ConcurrentHashMap.newKeySet();

  private final Set<Hook> hooks;
  private final Map<UUID, Long> raised = playerState();
  private final Map<UUID, Before> defenders = playerState();
  private final Map<UUID, Long> strikers = playerState();
  private final Map<UUID, Long> allies = playerState();
  private final Consumer<PlayerRef> pressed = this::recordRaise;

  protected ShieldAbility(MutationSlot slot, Class<C> config, Id icon, Hook hook, Hook... more) {
    super(slot, config, icon);
    hooks = EnumSet.of(hook, more);
    if (widensParries(getClass())) {
      WIDENERS.add(this);
    }
  }

  @Override
  public void unregister() {
    WIDENERS.remove(this);
    super.unregister();
  }

  /** The shield moves a subclass answers. */
  public enum Hook {
    BLOCK, PARRY, BASH, COUNTER, INTERPOSE
  }

  /** A hit the defender's raised shield took part of, after every other handler, still going ahead. */
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
  }

  /** A hit that landed on the raised shield within the parry window of raising it, facing its source. */
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
  }

  /** A Bulwark Bash the striker just landed on the target with this hit. */
  protected void onBash(PlayerRef striker, LivingRef target, EntityDamageByEntityEvent hit) {
  }

  /** A parry just spent the defender's counter stacks on a strike back at the attacker. */
  protected void onCounter(PlayerRef defender, LivingRef attacker, CounterSpend spend) {
  }

  /** The guard's shield just took {@code redirected} of a hit meant for a wounded ally. */
  protected void onInterpose(PlayerRef guard, PlayerRef ally, EntityDamageEvent hit, double redirected) {
  }

  /** How far from a wounded ally this ability's guard may stand and still cover it. */
  protected double coverRange(PlayerRef guard, LivingRef ally) {
    return Guard.COVER_RANGE;
  }

  /**
   * How long after raising the shield a hit still counts as a parry. An ability that overrides this widens the window
   * for every ability of the player who holds it.
   */
  protected long parryWindowMillis(PlayerRef defender, EntityDamageByEntityEvent hit) {
    return PARRY_WINDOW_MILLIS;
  }

  private static boolean widensParries(Class<?> type) {
    try {
      type.getDeclaredMethod("parryWindowMillis", PlayerRef.class, EntityDamageByEntityEvent.class);
      return true;
    } catch (NoSuchMethodException none) {
      return false;
    }
  }

  private static long parryWindow(PlayerRef defender, EntityDamageByEntityEvent hit) {
    long window = PARRY_WINDOW_MILLIS;
    for (ShieldAbility<?> widener : WIDENERS) {
      if (widener.usable() && widener.getActiveLevel(defender) > 0) {
        window = Math.max(window, widener.parryWindowMillis(defender, hit));
      }
    }
    return window;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void raise(PlayerInteractEvent e) {
    InteractAction action = e.action();
    PlayerRef p = e.player();
    if (action == InteractAction.RIGHT_CLICK_AIR || action == InteractAction.RIGHT_CLICK_BLOCK) {
      if (hooks.contains(Hook.PARRY) || hooks.contains(Hook.COUNTER)) {
        GuardRaise.listen(this, pressed);
      }
      recordRaise(p);
    }
  }

  private void recordRaise(PlayerRef p) {
    if ((hooks.contains(Hook.PARRY) || hooks.contains(Hook.COUNTER))
        && BlockingShields.held(this, p) && getActiveLevel(p) > 0) {
      raised.put(p.uuid(), System.currentTimeMillis());
    }
  }

  /** A bash ability rides Bulwark Bash's lunge where kernels run: the sprint that leads into it grants it. */
  @Handle(priority = EventPriority.MONITOR)
  public void sprint(PlayerToggleSprintEvent e) {
    if (e.isSprinting() && hooks.contains(Hook.BASH) && getActiveLevel(e.player()) > 0) {
      GuardFx.grant(e.player(), BlockingDeclarations.KERNEL_BASH, getActiveLevel(e.player()));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void beforeGuard(EntityDamageByEntityEvent e) {
    if (AbilityDamage.dealing()) {
      return;
    }
    if (e.entity() instanceof PlayerRef defender && getActiveLevel(defender) > 0) {
      defenders.put(defender.uuid(), new Before(e.dispatchId(), timed(defender, e)));
    }
    if (hooks.contains(Hook.BASH) && e.damager() instanceof PlayerRef striker && e.entity() instanceof LivingRef
        && getActiveLevel(striker) > 0 && BlockingShields.isShield(striker.inventory().offHand())
        && !striker.hasCooldown(BlockingShields.SHIELD)) {
      strikers.put(striker.uuid(), e.dispatchId());
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void afterGuard(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef defender) {
      Before before = defenders.get(defender.uuid());
      if (before != null && before.hit() == e.dispatchId()) {
        defenders.remove(defender.uuid());
        settleDefence(defender, before.parry(), e);
      }
    }
    if (e.damager() instanceof PlayerRef striker && strikers.remove(striker.uuid(), e.dispatchId())) {
      if (!e.isCancelled() && striker.hasCooldown(BlockingShields.SHIELD) && e.entity() instanceof LivingRef target) {
        bashed(striker, target);
        onBash(striker, target, e);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void beforeCover(EntityDamageEvent e) {
    if (hooks.contains(Hook.INTERPOSE) && e.entity() instanceof PlayerRef ally && Guard.cover(this, ally, e, this::coverRange)) {
      allies.put(ally.uuid(), e.dispatchId());
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void afterCover(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef ally) || !allies.remove(ally.uuid(), e.dispatchId())) {
      return;
    }
    Guard.Cover cover = Guard.covered(e);
    if (cover != null && !e.isCancelled() && getActiveLevel(cover.guard()) > 0) {
      GuardFx.tether(this, cover.guard(), ally, BlockingDeclarations.CUE_INTERPOSE, null, cover.guard(), (FxEmitter none) -> {
      });
      onInterpose(cover.guard(), ally, e, cover.redirected());
    }
  }

  private boolean timed(PlayerRef defender, EntityDamageByEntityEvent e) {
    if (!hooks.contains(Hook.PARRY) && !hooks.contains(Hook.COUNTER)) {
      return false;
    }
    Long at = raised.get(defender.uuid());
    return at != null && System.currentTimeMillis() - at <= parryWindow(defender, e) + GuardRaise.slack()
        && defender.isBlocking() && BlockingShields.held(this, defender) && BlockingParry.faces(defender, e.damager(), FACING);
  }

  private void settleDefence(PlayerRef defender, boolean parry, EntityDamageByEntityEvent e) {
    LivingRef attacker = BlockingParry.attacker(e.damager());
    boolean blocked = !e.isCancelled() && BlockingShields.blocker(this, e) != null;
    if (parry && (e.isCancelled() || blocked)) {
      raised.remove(defender.uuid());
      parried(defender, attacker);
      if (hooks.contains(Hook.COUNTER) && attacker != null) {
        CounterSpend spend = Guard.counter(this, defender, attacker, e);
        if (spend != null) {
          onCounter(defender, attacker, spend);
        }
      }
      if (hooks.contains(Hook.PARRY)) {
        onParry(defender, attacker, e);
      }
      return;
    }
    if (!blocked) {
      return;
    }
    if (hooks.contains(Hook.COUNTER)) {
      Guard.gain(defender, e, 1, Guard.MAX_STACKS);
    }
    if (hooks.contains(Hook.BLOCK)) {
      onBlocked(defender, attacker, e);
    }
  }

  /** The parry flash and hit-stop a capable client plays for both players; nothing is drawn elsewhere. */
  private void parried(PlayerRef defender, @Nullable LivingRef attacker) {
    FxArgs.Builder args = FxArgs.builder().integer("hitstop", PARRY_HITSTOP_TICKS);
    if (attacker != null) {
      args.entity("attacker", attacker.uuid());
    }
    GuardFx.accent(this, defender, BlockingDeclarations.CUE_PARRY, args.build(), defender);
  }

  /** The bash ripple ahead of the striker; nothing is drawn where shockwaves are not. */
  private void bashed(PlayerRef striker, LivingRef target) {
    GuardFx.shock(target.location(), BASH_SHOCK_RADIUS, 0.6D, striker);
    GuardFx.accent(this, striker, BlockingDeclarations.CUE_BASH,
        GuardFx.toward(target.location().position().subtract(striker.location().position())), striker);
  }

  /** A counter: the parried hit, the stacks it spent, and the damage its strike dealt. */
  public record CounterSpend(EntityDamageByEntityEvent hit, int stacks, double dealt) {
  }

  private record Before(long hit, boolean parry) {
  }

  /**
   * The copies of the replaced Blocking originals one player's abilities share: counter stacks, the counter strike
   * of a parry, and the cover of a wounded ally.
   */
  public static final class Guard {
    /** Counter Guard's stack cap at its middle level. */
    public static final int MAX_STACKS = 5;
    /** Counter Guard's strike: this much plus {@link #DAMAGE_PER_STACK} per stack spent. */
    public static final double BASE_COUNTER_DAMAGE = 2D;
    public static final double DAMAGE_PER_STACK = 0.5D;
    /** Interpose's reach, share and wounded-ally health line at its middle level. */
    public static final double COVER_RANGE = 6D;
    public static final double COVER_SHARE = 0.4D;
    public static final double COVER_HEALTH = 0.4D;
    /** The farthest any ability lets a guard cover from. */
    public static final double MAX_COVER_RANGE = 24D;

    private static final Map<UUID, Integer> STACKS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> COUNTED = new ConcurrentHashMap<>();
    private static final Map<UUID, CounterSpend> COUNTERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Cover> COVERS = new ConcurrentHashMap<>();

    private Guard() {
    }

    /** Whether the player holds Bastion Stance's pose: sneaking behind a raised shield. */
    public static boolean inStance(PlayerRef p) {
      return p.isSneaking() && p.isBlocking() && BlockingShields.held(null, p);
    }

    public static int stacks(PlayerRef p) {
      return STACKS.getOrDefault(p.uuid(), 0);
    }

    /** Adds {@code amount} stacks for {@code hit}, once per hit however many abilities ask, up to {@code cap}. */
    public static void gain(PlayerRef p, AdaptEvent hit, int amount, int cap) {
      Long before = COUNTED.put(p.uuid(), hit.dispatchId());
      if (before == null || before != hit.dispatchId()) {
        add(p, amount, cap);
      }
    }

    /** Adds {@code amount} stacks, never above {@code cap} nor below what the player holds. */
    public static void add(PlayerRef p, int amount, int cap) {
      Integer now = STACKS.compute(p.uuid(), (UUID id, Integer held) -> {
        int before = held == null ? 0 : held;
        return Math.max(before, Math.min(cap, before + amount));
      });
      GuardFx.pips(p, now == null ? 0 : now, Math.max(cap, MAX_STACKS));
    }

    /** Spends up to {@code most} stacks and returns how many were spent. */
    public static int spend(PlayerRef p, int most) {
      int[] spent = new int[1];
      STACKS.computeIfPresent(p.uuid(), (UUID id, Integer held) -> {
        spent[0] = Math.min(Math.max(0, most), held);
        int left = held - spent[0];
        return left > 0 ? left : null;
      });
      if (spent[0] > 0) {
        GuardFx.pips(p, stacks(p), MAX_STACKS);
      }
      return spent[0];
    }

    /** The counter of this parried hit: spends every stack once and strikes the attacker; null without stacks. */
    static @Nullable CounterSpend counter(PairAbility<?> owner, PlayerRef defender, LivingRef attacker,
                                          EntityDamageByEntityEvent hit) {
      CounterSpend done = COUNTERS.get(defender.uuid());
      if (done != null && done.hit().dispatchId() == hit.dispatchId()) {
        return done;
      }
      if (stacks(defender) <= 0 || !attacker.isValid() || attacker.isDead() || !owner.canDamageTarget(defender, attacker)) {
        return null;
      }
      int stacks = spend(defender, Integer.MAX_VALUE);
      CounterSpend spend = new CounterSpend(hit, stacks, strike(owner, defender, attacker, stacks));
      COUNTERS.put(defender.uuid(), spend);
      return spend;
    }

    /** Stacks the counter of {@code hit} spent, 0 when that hit drew no counter. */
    static int countered(PlayerRef defender, AdaptEvent hit) {
      CounterSpend done = COUNTERS.get(defender.uuid());
      return done != null && done.hit().dispatchId() == hit.dispatchId() ? done.stacks() : 0;
    }

    /** Counter Guard's strike for {@code stacks} spent stacks, dealt now; the damage it dealt. */
    public static double strike(PairAbility<?> owner, PlayerRef defender, LivingRef attacker, int stacks) {
      double before = attacker.health() + attacker.absorption();
      double damage = BASE_COUNTER_DAMAGE + (stacks * DAMAGE_PER_STACK);
      AbilityDamage.deal(attacker, damage, defender);
      BlockingCounterGuard.reflectDischarge(owner, defender, attacker.location());
      double dealt = Math.max(0D, Math.min(damage, before - (attacker.health() + attacker.absorption())));
      return dealt <= 0D ? damage : dealt;
    }

    /**
     * Covers a wounded ally once per hit: the nearest sneak-blocking guard within reach who holds {@code owner}
     * takes {@link #COVER_SHARE} of it on the shield. True when this hit is covered by such a guard.
     */
    static boolean cover(PairAbility<?> owner, PlayerRef ally, EntityDamageEvent e, ToDoubleBiFunction<PlayerRef, LivingRef> range) {
      Cover done = COVERS.get(ally.uuid());
      if (done != null && done.hit().dispatchId() == e.dispatchId()) {
        return owner.getActiveLevel(done.guard()) > 0;
      }
      if (e.damage() <= 0D || ally.maxHealth() <= 0D || ally.health() > ally.maxHealth() * COVER_HEALTH) {
        return false;
      }
      PlayerRef guard = guardFor(owner, ally, MAX_COVER_RANGE, true, range);
      if (guard == null) {
        return false;
      }
      double redirected = e.damage() * COVER_SHARE;
      e.setDamage(e.damage() - redirected);
      COVERS.put(ally.uuid(), new Cover(e, guard, redirected));
      takeOnShield(owner, guard, redirected);
      return true;
    }

    static @Nullable Cover covered(EntityDamageEvent e) {
      Cover cover = COVERS.get(e.entity().uuid());
      return cover != null && cover.hit().dispatchId() == e.dispatchId() ? cover : null;
    }

    /**
     * The nearest other player who blocks (sneaking too, with {@code sneaking}), holds {@code owner}, and stands
     * within the reach {@code range} gives that guard, at most {@code scan} blocks from the ally.
     */
    public static @Nullable PlayerRef guardFor(PairAbility<?> owner, LivingRef ally, double scan, boolean sneaking,
                                               ToDoubleBiFunction<PlayerRef, LivingRef> range) {
      PlayerRef best = null;
      double bestDistance = Double.MAX_VALUE;
      for (EntityRef near : ally.nearbyEntities(scan, scan, scan)) {
        if (!(near instanceof PlayerRef guard) || guard.uuid().equals(ally.uuid()) || !guard.isBlocking()
            || (sneaking && !guard.isSneaking()) || !BlockingShields.held(owner, guard) || owner.getActiveLevel(guard) <= 0) {
          continue;
        }
        double reach = Math.min(scan, range.applyAsDouble(guard, ally));
        double distance = guard.location().distanceSquared(ally.location());
        if (distance <= reach * reach && distance < bestDistance) {
          bestDistance = distance;
          best = guard;
        }
      }
      return best;
    }

    /** Wears the guard's shield for {@code damage} it took for someone else, a point per point, never breaking it. */
    public static void takeOnShield(PairAbility<?> owner, PlayerRef guard, double damage) {
      int cost = Math.max(1, (int) Math.ceil(damage));
      AdaptApi.scheduler().runEntity(guard, () -> BlockingShields.wear(owner, guard, cost));
    }

    static void forget(UUID player) {
      STACKS.remove(player);
      COUNTED.remove(player);
      COUNTERS.remove(player);
      COVERS.remove(player);
    }

    static void clear() {
      STACKS.clear();
      COUNTED.clear();
      COUNTERS.clear();
      COVERS.clear();
    }

    record Cover(EntityDamageEvent hit, PlayerRef guard, double redirected) {
    }
  }
}
