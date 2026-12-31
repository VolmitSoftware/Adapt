package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingCounterGuard;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.ToDoubleBiFunction;

/**
 * A Blocking ability that answers a shield move as it happens: a hit the raised shield stopped, a parry, a Bulwark
 * Bash, a counter, or an Interpose.
 *
 * <p>A player who mutated Blocking reads 0 on the originals its upgrades stand in for (Perfect Guard, Counter Guard,
 * Mirror Block, Interpose, Bastion Stance, Shield Wall, Tempered Guard), so their code never runs for anyone who
 * holds one of these abilities. This kit carries small copies of their rules instead: Perfect Guard's timed raise,
 * Counter Guard's stacks and strike, Interpose's cover of an ally and Bastion Stance's sneak-block. Several
 * abilities of one player share one copy: one stack per blocked hit, one counter per parry, one cover per hit.
 */
public abstract class ShieldAbility<C extends PairAbility.Config> extends PairAbility<C> {
  /** Perfect Guard's window at its middle level, from raising the shield to the hit, in milliseconds. */
  public static final long PARRY_WINDOW_MILLIS = 300L;
  private static final double FACING = 0.15D;
  private static final int PARRY_HITSTOP_TICKS = 3;
  private static final Set<ShieldAbility<?>> ALL = ConcurrentHashMap.newKeySet();
  private static final Set<ShieldAbility<?>> WIDENERS = ConcurrentHashMap.newKeySet();

  private final Set<Hook> hooks;
  private final BlockingParry raised = new BlockingParry(this, playerState());
  private final Map<UUID, Before> defenders = playerState();
  private final Map<UUID, Long> allies = playerState();
  private final Subscription bashes;

  protected ShieldAbility(MutationSlot slot, Class<C> config, Id icon, Hook hook, Hook... more) {
    super(slot, config, icon);
    hooks = EnumSet.of(hook, more);
    ALL.add(this);
    if (widensParries(getClass())) {
      WIDENERS.add(this);
    }
    bashes = hooks.contains(Hook.BASH) ? BashLanded.listen(this::bashLanded) : Subscription.NONE;
  }

  @Override
  public void unregister() {
    bashes.cancel();
    ALL.remove(this);
    WIDENERS.remove(this);
    super.unregister();
  }

  /** The shared {@link Guard} state goes with the last of the player's abilities that could read it. */
  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0 && ALL.stream().noneMatch((ShieldAbility<?> ability) -> ability.getLevel(player) > 0)) {
      Guard.forget(player.uuid());
    }
  }

  /** The shield moves a subclass answers. */
  public enum Hook {
    BLOCK, PARRY, BASH, COUNTER, INTERPOSE
  }

  /** A hit the defender's raised shield took part of, after every other handler, still going ahead. */
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
  }

  /**
   * A hit within the parry window of raising the shield, facing its source. The parry negates a hit the shield was
   * not yet blocking, as Perfect Guard does.
   */
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
  }

  /** A Bulwark Bash or Tempered Aegis bash the striker just landed on the target. */
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
  }

  /** The defender just lowered a raised shield. */
  protected void onLowered(PlayerRef defender) {
  }

  /**
   * Runs {@link #onBlocked} and the Counter stacks of every Blocking ability {@code owner} holds, as if the owner's
   * shield had blocked {@code hit}; never a parry. Stacks rise once per hit however often this runs; callers rate
   * limit their own sources.
   */
  public static void creditBlock(PlayerRef owner, LivingRef attacker, EntityDamageByEntityEvent hit) {
    for (ShieldAbility<?> ability : ALL) {
      if ((!ability.hooks.contains(Hook.COUNTER) && !ability.hooks.contains(Hook.BLOCK))
          || ability.getActiveLevel(owner) <= 0) {
        continue;
      }
      if (ability.hooks.contains(Hook.COUNTER)) {
        Guard.gain(owner, hit, 1, Guard.MAX_STACKS);
      }
      if (ability.hooks.contains(Hook.BLOCK)) {
        ability.onBlocked(owner, attacker, hit);
      }
    }
  }

  private void bashLanded(BashLanded bash) {
    if (getActiveLevel(bash.striker()) > 0) {
      onBash(bash.striker(), bash.target(), bash);
    }
  }

  /** A parry just spent the defender's counter stacks on a strike back at the attacker. */
  protected void onCounter(PlayerRef defender, LivingRef attacker, CounterSpend spend) {
  }

  /** The guard's shield just took {@code redirected} of a hit meant for an ally ({@link Guard#allyOf}). */
  protected void onInterpose(PlayerRef guard, LivingRef ally, EntityDamageEvent hit, double redirected) {
  }

  /** Whether a cover draws the shared interpose tether; false for an ability whose own cue shows the cover. */
  protected boolean coverTether() {
    return true;
  }

  /** How far from an ally this ability's guard may stand and still cover it. */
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

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void raise(PlayerInteractEvent e) {
    if (parries()) {
      raised.raise(e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void beforeGuard(EntityDamageByEntityEvent e) {
    if ((!parries() && !hooks.contains(Hook.BLOCK)) || AbilityDamage.dealing()) {
      return;
    }
    if (e.entity() instanceof PlayerRef defender && getActiveLevel(defender) > 0) {
      boolean parry = timed(defender, e);
      defenders.put(defender.uuid(), new Before(e.dispatchId(), parry));
      if (parry && BlockingShields.blocker(this, e) == null) {
        e.setCancelled(true);
      }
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
  }

  @Handle(priority = EventPriority.MONITOR)
  public void lowered(PlayerStopUsingItemEvent e) {
    if (BlockingShields.isShield(e.item()) && getActiveLevel(e.player()) > 0) {
      onLowered(e.player());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void beforeCover(EntityDamageEvent e) {
    if (hooks.contains(Hook.INTERPOSE) && e.entity() instanceof LivingRef ally && Guard.cover(this, ally, e, this::coverRange)) {
      allies.put(ally.uuid(), e.dispatchId());
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void afterCover(EntityDamageEvent e) {
    if (!hooks.contains(Hook.INTERPOSE) || !(e.entity() instanceof LivingRef ally)
        || !allies.remove(ally.uuid(), e.dispatchId())) {
      return;
    }
    Guard.Cover cover = Guard.covered(e);
    if (cover != null && !e.isCancelled() && getActiveLevel(cover.guard()) > 0) {
      if (coverTether()) {
        GuardFx.tether(this, cover.guard(), ally, BlockingDeclarations.CUE_INTERPOSE, null, cover.guard(), (FxEmitter none) -> {
        });
      }
      onInterpose(cover.guard(), ally, e, cover.redirected());
    }
  }

  private boolean parries() {
    return hooks.contains(Hook.PARRY) || hooks.contains(Hook.COUNTER);
  }

  /**
   * Perfect Guard's rule: the hit lands within the window of raising a held shield, facing its source. Whether the
   * shield already blocks does not matter: a 26.x shield blocks only five ticks after the raise.
   */
  private boolean timed(PlayerRef defender, EntityDamageByEntityEvent e) {
    return parries() && raised.timed(defender, parryWindow(defender, e), System.currentTimeMillis())
        && BlockingShields.held(this, defender) && BlockingParry.faces(defender, e.damager(), FACING);
  }

  private void settleDefence(PlayerRef defender, boolean parry, EntityDamageByEntityEvent e) {
    LivingRef attacker = BlockingParry.attacker(e.damager());
    boolean blocked = !e.isCancelled() && BlockingShields.blocker(this, e) != null;
    if (parry && (e.isCancelled() || blocked)) {
      raised.consume(defender);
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

  /** A counter: the parried hit, the stacks it spent, and the damage its strike dealt. */
  public record CounterSpend(EntityDamageByEntityEvent hit, int stacks, double dealt) {
  }

  private record Before(long hit, boolean parry) {
  }

  /**
   * The copies of the replaced Blocking originals one player's abilities share: counter stacks, the counter strike
   * of a parry, and the cover of an ally.
   */
  public static final class Guard {
    /** Counter Guard's stack cap at its middle level. */
    public static final int MAX_STACKS = 5;
    /** Counter Guard's strike: this much plus {@link #DAMAGE_PER_STACK} per stack spent. */
    public static final double BASE_COUNTER_DAMAGE = 2D;
    public static final double DAMAGE_PER_STACK = 0.5D;
    /** Interpose's reach and share at its middle level. */
    public static final double COVER_RANGE = 6D;
    public static final double COVER_SHARE = 0.4D;
    /** The farthest any ability lets a guard cover from. */
    public static final double MAX_COVER_RANGE = 24D;

    private static final Map<UUID, Integer> STACKS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> COUNTED = new ConcurrentHashMap<>();
    private static final Map<UUID, CounterSpend> COUNTERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Cover> COVERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ARCED = new ConcurrentHashMap<>();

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
     * Counter Guard's damage for {@code stacks} spent stacks, dealt {@code delayTicks} from now if the attacker is still
     * there, with no discharge; false when nothing was scheduled.
     */
    public static boolean strikeLater(PlayerRef defender, LivingRef attacker, int stacks, long delayTicks) {
      double damage = BASE_COUNTER_DAMAGE + (stacks * DAMAGE_PER_STACK);
      return AdaptApi.scheduler().runEntity(attacker, () -> {
        if (attacker.isValid() && !attacker.isDead() && defender.isValid()) {
          AbilityDamage.deal(attacker, damage, defender);
        }
      }, delayTicks);
    }

    /**
     * Covers an ally ({@link #allyOf}) once per hit: the nearest blocking guard within reach who holds {@code owner}
     * and whose shield still has wear to give takes {@link #COVER_SHARE} of it on the shield. True when this hit is
     * covered by such a guard, whichever ability claimed it first.
     */
    public static boolean cover(PairAbility<?> owner, LivingRef ally, EntityDamageEvent e,
                                ToDoubleBiFunction<PlayerRef, LivingRef> range) {
      Cover done = COVERS.get(ally.uuid());
      if (done != null && done.hit().dispatchId() == e.dispatchId()) {
        return owner.getActiveLevel(done.guard()) > 0;
      }
      if (e.damage() <= 0D || !coverable(ally)) {
        return false;
      }
      PlayerRef guard = guardFor(owner, ally, MAX_COVER_RANGE, false, range,
          (PlayerRef candidate) -> allyOf(candidate, ally) && absorbs(candidate));
      if (guard == null) {
        return false;
      }
      double redirected = e.damage() * COVER_SHARE;
      e.setDamage(e.damage() - redirected);
      Cover cover = new Cover(e, guard, redirected);
      COVERS.put(ally.uuid(), cover);
      takeOnShield(owner, guard, redirected);
      if (!(ally instanceof PlayerRef)) {
        AdaptApi.scheduler().runEntity(guard, () -> COVERS.remove(ally.uuid(), cover), 1);
      }
      return true;
    }

    /** Whether anyone could count {@code victim} as an ally, checked before any guard is looked for. */
    private static boolean coverable(LivingRef victim) {
      return victim instanceof PlayerRef || victim.has(EntityTrait.VILLAGER) || victim.has(EntityTrait.GOLEM)
          || victim.tameOwner() != null;
    }

    /** The cover a guard gave this hit, or null when none did. */
    public static @Nullable Cover covered(EntityDamageEvent e) {
      Cover cover = COVERS.get(e.entity().uuid());
      return cover != null && cover.hit().dispatchId() == e.dispatchId() ? cover : null;
    }

    /**
     * Whom a guard may cover: another player, the guard's own tamed animal or bound golem, or a villager or wandering
     * trader.
     */
    public static boolean allyOf(PlayerRef guard, LivingRef victim) {
      if (victim.uuid().equals(guard.uuid())) {
        return false;
      }
      if (victim instanceof PlayerRef || victim.has(EntityTrait.VILLAGER) || TamePets.isOwnedPet(victim, guard.uuid())) {
        return true;
      }
      return victim.has(EntityTrait.GOLEM) && GolemancyRuntime.handle(victim)
          .map((GolemHandle golem) -> guard.uuid().equals(golem.owner())).orElse(false);
    }

    /**
     * The nearest other player who blocks (sneaking too, with {@code sneaking}), holds {@code owner}, and stands
     * within the reach {@code range} gives that guard, at most {@code scan} blocks from the ally.
     */
    public static @Nullable PlayerRef guardFor(PairAbility<?> owner, LivingRef ally, double scan, boolean sneaking,
                                               ToDoubleBiFunction<PlayerRef, LivingRef> range) {
      return guardFor(owner, ally, scan, sneaking, range, (PlayerRef guard) -> BlockingShields.held(owner, guard));
    }

    private static @Nullable PlayerRef guardFor(PairAbility<?> owner, LivingRef ally, double scan, boolean sneaking,
                                                ToDoubleBiFunction<PlayerRef, LivingRef> range, Predicate<PlayerRef> accept) {
      List<PlayerProfile> candidates = owner.learnedCandidates(AdaptApi.clock().millis());
      if (candidates.isEmpty()) {
        return null;
      }
      PlayerRef best = null;
      double bestDistance = Double.MAX_VALUE;
      Loc at = ally.location();
      for (PlayerProfile candidate : candidates) {
        PlayerRef guard = candidate.player();
        if (guard == null || !guard.isOnline() || guard.uuid().equals(ally.uuid()) || !AdaptApi.scheduler().owns(guard)) {
          continue;
        }
        double distance = guard.location().distanceSquared(at);
        if (distance > scan * scan || distance >= bestDistance || !guard.isBlocking()
            || (sneaking && !guard.isSneaking()) || owner.getActiveLevel(guard) <= 0 || !accept.test(guard)) {
          continue;
        }
        double reach = Math.min(scan, range.applyAsDouble(guard, ally));
        if (distance <= reach * reach) {
          bestDistance = distance;
          best = guard;
        }
      }
      return best;
    }

    /**
     * Wears the guard's shield for {@code damage} it took for someone else, a point per point, never breaking it. A
     * shield on its last point takes nothing, since the wear could never land; false then, and the caller keeps the
     * whole hit where it was.
     */
    public static boolean takeOnShield(PairAbility<?> owner, PlayerRef guard, double damage) {
      if (!absorbs(guard)) {
        return false;
      }
      int cost = Math.max(1, (int) Math.ceil(damage));
      AdaptApi.scheduler().runEntity(guard, () -> BlockingShields.wear(owner, guard, cost));
      return true;
    }

    /**
     * Settles a hit {@code owner} cancelled as a block outside vanilla's shield arc: the preferred shield wears a point
     * per point of it, the block sound plays, and Mirror Guard's block listeners, then {@link #creditBlock} for a
     * natural living attacker, run. Never a parry. Runs once per hit however many abilities call it; nothing happens
     * while the shield is on its last durability point.
     */
    public static void blockedFromArc(PairAbility<?> owner, PlayerRef defender, EntityDamageByEntityEvent hit) {
      if (!defender.uuid().equals(hit.entity().uuid())) {
        return;
      }
      Long before = ARCED.put(defender.uuid(), hit.dispatchId());
      if ((before != null && before == hit.dispatchId()) || !takeOnShield(owner, defender, hit.damage())) {
        return;
      }
      Fx.now(owner, defender, FxPriority.COMBAT, FxKind.FUNCTIONAL, defender).sound(Sounds.ITEM_SHIELD_BLOCK, 1.0F, 1.0F);
      MirrorGuard.notifyBlocked(defender, hit);
      LivingRef attacker = BlockingParry.attacker(hit.damager());
      if (attacker != null && !Mutations.farmed(defender, attacker)) {
        creditBlock(defender, attacker, hit);
      }
    }

    /** Whether the guard's held shield has more than its last point of durability. */
    private static boolean absorbs(PlayerRef guard) {
      ItemRef shield = BlockingShields.preferred(guard);
      return BlockingShields.isShield(shield) && shield.maxDamage() - shield.damage() > 1;
    }

    static void forget(UUID player) {
      STACKS.remove(player);
      COUNTED.remove(player);
      COUNTERS.remove(player);
      COVERS.remove(player);
      ARCED.remove(player);
    }

    static void clear() {
      STACKS.clear();
      COUNTED.clear();
      COUNTERS.clear();
      COVERS.clear();
      ARCED.clear();
    }

    /** A covered hit: the guard whose shield took {@code redirected} of it. */
    public record Cover(EntityDamageEvent hit, PlayerRef guard, double redirected) {
    }
  }
}
