package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.fx.AuraBeam;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.ObjIntConsumer;

/**
 * The Growth Aura engine: every learner pulses on a fixed interval, sampling random spots around them and ageing the
 * crops found there at the cost of hunger. The work is spread over ticks with bounded queues. Grown crops are recorded
 * like bone meal, so they never count as natural growth.
 */
public final class HerbalismGrowthPulses {
  private static final int PLAYER_CHECKS_PER_TICK = 32;
  private static final int LOCATION_SAMPLES_PER_TICK = 32;
  private static final int MUTATIONS_PER_TICK = 16;
  private static final GrowthWorkBudget SAMPLE_BUDGET = new GrowthWorkBudget(2 * LOCATION_SAMPLES_PER_TICK);
  private static final GrowthWorkBudget MUTATION_BUDGET = new GrowthWorkBudget(2 * MUTATIONS_PER_TICK);
  private static final int COMPLETIONS_PER_TICK = 16;
  private static final int MAX_QUEUED_SAMPLES = 4096;
  private static final int MAX_QUEUED_MUTATIONS = 4096;
  private static final int MAX_QUEUED_COMPLETIONS = 2048;
  private static final long ROSTER_REFRESH_MILLIS = 5000L;
  private static final long PULSE_INTERVAL_MILLIS = 850L;
  private static final Rgb AURA_GREEN = Rgb.of(0x9BE07A);
  private static final long IDLE_CHECK_MILLIS = 250L;
  private static final List<Id> AURA_OWNERS = List.of(HerbalismGrowthAura.ID, Wildgrowth.ID);
  private static final Map<Id, HerbalismGrowthPulses> AURAS = new ConcurrentHashMap<>();

  private final AuraBeam beam;
  private final Adaptation<?> owner;
  private final Planner planner;
  private final ObjIntConsumer<PlayerRef> onGrown;
  private final Map<UUID, Long> nextCheckAt;
  private final PriorityBlockingQueue<PlayerCheck> playerQueue = new PriorityBlockingQueue<>();
  private final Set<UUID> queuedPlayers = ConcurrentHashMap.newKeySet();
  private final Map<UUID, GrowthPulse> pendingPulses = new ConcurrentHashMap<>();
  private final Queue<GrowthSample> locationSamples = new ConcurrentLinkedQueue<>();
  private final AtomicInteger queuedSamples = new AtomicInteger();
  private final PriorityBlockingQueue<GrowthMutation> mutations = new PriorityBlockingQueue<>();
  private final AtomicInteger queuedMutations = new AtomicInteger();
  private final Queue<GrowthPulse> completedPulses = new ConcurrentLinkedQueue<>();
  private final AtomicInteger queuedCompletions = new AtomicInteger();
  private volatile long nextRosterRefreshAt;

  /** What one owner grows. All methods run on the player's thread. */
  public interface Planner {
    /** The pulse a player at {@code level} starts now; it may also do the owner's own pulse work. */
    Pulse plan(PlayerRef player, int level);

    /** The pulse {@link #plan} would start, without doing any of the owner's pulse work. */
    default Pulse preview(PlayerRef player, int level) {
      return plan(player, level);
    }

    /** Runs on the player's thread each time a pulse starts for {@code player} at {@code level}. */
    default void started(PlayerRef player, int level) {
    }

    boolean grows(PlayerRef player, Id block);

    /** Where a pulse for the player is centred. */
    default Loc center(PlayerRef player) {
      return player.location();
    }

    /** Food level the hunger cost never takes the player under. */
    int foodFloor(PlayerRef player);

    /** Runs on the block's thread after {@code block} grew {@code stages} stages for {@code player}. */
    default void grew(PlayerRef player, BlockRef block, int stages) {
    }
  }

  public record Pulse(double radius, int samples, double strength, double foodCost, boolean surfaceOnly) {
  }

  /** A running aura: where it is centred, how far it reaches and the growth stages each sample gives. */
  public record Aura(Loc center, double radius, double growthScale) {
  }

  /** {@code onGrown} receives the stages each sample grew. */
  public HerbalismGrowthPulses(Adaptation<?> owner, Map<UUID, Long> nextCheckAt, Planner planner,
                               ObjIntConsumer<PlayerRef> onGrown) {
    this.owner = owner;
    this.nextCheckAt = nextCheckAt;
    this.planner = planner;
    this.onGrown = onGrown;
    this.beam = new AuraBeam(owner, AURA_GREEN, 3500L);
    if (AURA_OWNERS.contains(owner.getId())) {
      AURAS.put(owner.getId(), this);
    }
  }

  /**
   * The player's running Growth Aura or Wildgrowth: learned, enabled and above its food floor; null when neither runs.
   */
  public static @Nullable Aura aura(PlayerRef player) {
    for (Id id : AURA_OWNERS) {
      HerbalismGrowthPulses pulses = AURAS.get(id);
      if (pulses == null || !pulses.owner.isEnabled()) {
        continue;
      }
      int level = pulses.owner.getActiveLevel(player);
      if (level <= 0 || player.foodLevel() <= pulses.planner.foodFloor(player)) {
        continue;
      }
      Pulse pulse = pulses.planner.preview(player, level);
      return new Aura(pulses.planner.center(player), pulse.radius(), pulse.strength());
    }
    return null;
  }

  public boolean hasDemand() {
    return !playerQueue.isEmpty()
        || !queuedPlayers.isEmpty()
        || !pendingPulses.isEmpty()
        || queuedSamples.get() > 0
        || !locationSamples.isEmpty()
        || queuedMutations.get() > 0
        || !mutations.isEmpty()
        || queuedCompletions.get() > 0
        || !completedPulses.isEmpty();
  }

  public void tick() {
    long now = System.currentTimeMillis();
    refreshRoster(now);
    processLocationSamples();
    processMutations(now);
    processCompletions();
    processPlayers(now);
  }

  /** Drops everything queued for a player who left. */
  public void forget(UUID id) {
    beam.release(id);
    nextCheckAt.remove(id);
    GrowthPulse pulse = pendingPulses.remove(id);
    if (pulse != null) {
      pulse.cancelled = true;
    }
    if (queuedPlayers.remove(id)) {
      playerQueue.removeIf((PlayerCheck check) -> check.id.equals(id));
    }
  }

  static int workFor(int queued, int limit) {
    return Math.min(Math.max(0, queued), Math.max(0, limit));
  }

  /** Whether the player may age this block: interaction, placement and both protection probes allow it. */
  public static boolean mayGrow(Adaptation<?> owner, PlayerRef player, BlockRef block) {
    return owner.canInteract(player, block.location())
        && owner.canBlockPlace(player, block.location())
        && ProtectionProbes.attemptBlockUse(player, block)
        && ProtectionProbes.attemptBlockPlaceProbe(player, block);
  }

  public static int sampleCountForRadius(double radius) {
    double limit = Math.max(3D, Math.min(Math.max(0D, radius * radius), 256D));
    return (int) Math.ceil(limit);
  }

  private void refreshRoster(long now) {
    if (now < nextRosterRefreshAt) {
      return;
    }
    nextRosterRefreshAt = now + ROSTER_REFRESH_MILLIS;
    for (PlayerProfile adaptPlayer : owner.learnedCandidates(now)) {
      PlayerRef p = adaptPlayer.player();
      if (p != null) {
        queuePlayer(p.uuid());
      }
    }
  }

  private void processPlayers(long now) {
    for (int i = 0; i < PLAYER_CHECKS_PER_TICK; i++) {
      PlayerCheck first = playerQueue.peek();
      if (first == null || first.dueAt > now) {
        break;
      }
      PlayerCheck check = playerQueue.poll();
      if (check == null) {
        break;
      }
      UUID id = check.id;
      queuedPlayers.remove(id);
      PlayerRef p = AdaptApi.platform().host().player(id);
      if (p == null) {
        nextCheckAt.remove(id);
        pendingPulses.remove(id);
        continue;
      }
      owner.withPlayerThread(p, () -> evaluatePlayer(p));
    }
  }

  private void evaluatePlayer(PlayerRef p) {
    UUID id = p.uuid();
    if (!p.isOnline() || owner.getLevel(p) <= 0) {
      nextCheckAt.remove(id);
      pendingPulses.remove(id);
      return;
    }

    long now = System.currentTimeMillis();
    int level = owner.getActiveLevel(p);
    Pulse plan = level > 0 ? planner.plan(p, level) : null;
    if (plan != null) {
      beam.hold(p, plan.radius());
    }
    if (plan == null || pendingPulses.containsKey(id) || AdaptApi.players().find(p).isEmpty()) {
      nextCheckAt.put(id, now + IDLE_CHECK_MILLIS);
      queuePlayer(id);
      return;
    }

    nextCheckAt.put(id, now + PULSE_INTERVAL_MILLIS);
    startGrowthPulse(p, plan);
    planner.started(p, level);
    queuePlayer(id);
  }

  private void startGrowthPulse(PlayerRef p, Pulse plan) {
    double radius = plan.radius();
    // Skip generating offsets a full queue would discard.
    int sampleCount = Math.min(plan.samples(), MAX_QUEUED_SAMPLES - queuedSamples.get());
    if (sampleCount <= 0) {
      return;
    }

    ThreadLocalRandom random = ThreadLocalRandom.current();
    Loc center = planner.center(p);
    GrowthPulse pulse = new GrowthPulse(p, sampleCount);
    pendingPulses.put(p.uuid(), pulse);
    for (int i = 0; i < sampleCount; i++) {
      double angle = Math.toRadians(random.nextDouble(360D));
      int y = random.nextInt(-1, 2);
      double reach = radius <= 0D ? 0D : random.nextDouble(radius);
      Loc target = center.add(Math.sin(angle) * reach, y * reach, Math.cos(angle) * reach);
      GrowthSample sample = new GrowthSample(target, plan.strength(), plan.foodCost(), plan.surfaceOnly(), pulse);
      if (!offerLocationSample(sample)) {
        completeGrowthSample(pulse, 0);
      }
    }
  }

  private boolean offerLocationSample(GrowthSample sample) {
    int queued = queuedSamples.incrementAndGet();
    if (queued > MAX_QUEUED_SAMPLES) {
      queuedSamples.decrementAndGet();
      return false;
    }
    locationSamples.add(sample);
    return true;
  }

  private void processLocationSamples() {
    long tick = AdaptApi.clock().tick();
    int attempts = SAMPLE_BUDGET.take(tick, workFor(queuedSamples.get(), LOCATION_SAMPLES_PER_TICK));
    int inspected = 0;
    while (inspected < attempts) {
      GrowthSample sample = locationSamples.poll();
      if (sample == null) {
        SAMPLE_BUDGET.refund(tick, attempts - inspected);
        break;
      }
      queuedSamples.decrementAndGet();
      if (sample.pulse.cancelled) {
        continue;
      }
      inspected++;
      if (!AdaptApi.scheduler().runAt(sample.location, () -> inspectLocationSample(sample))) {
        completeGrowthSample(sample.pulse, 0);
      }
    }
  }

  private void inspectLocationSample(GrowthSample sample) {
    if (sample.pulse.cancelled) {
      return;
    }
    BlockRef block = sample.location.world().blockAt(sample.location);
    if (sample.surfaceOnly && block.world().highestBlockY(sample.location.blockX(), sample.location.blockZ()) + 1 != block.y()) {
      completeGrowthSample(sample.pulse, 0);
      return;
    }
    if (block.type().isAir()) {
      completeGrowthSample(sample.pulse, 0);
      return;
    }
    BlockStateRef ageable = block.state();
    boolean real = HerbalismFidelity.realGrowth();
    if (ageable.age() < 0 && !real) {
      completeGrowthSample(sample.pulse, 0);
      return;
    }

    int remainingAge = ageable.age() < 0 ? (int) Math.max(1D, sample.strength) : ageable.maxAge() - ageable.age();
    if (remainingAge <= 0) {
      completeGrowthSample(sample.pulse, 0);
      return;
    }
    int increments = (int) Math.max(1D, Math.min(sample.strength, remainingAge));
    long dueAt = System.currentTimeMillis() + ThreadLocalRandom.current().nextLong(1500L, 3001L);
    if (!offerMutation(new GrowthMutation(sample.location, increments, sample.foodCost, dueAt, sample.pulse))) {
      completeGrowthSample(sample.pulse, 0);
    }
  }

  private boolean offerMutation(GrowthMutation mutation) {
    int queued = queuedMutations.incrementAndGet();
    if (queued > MAX_QUEUED_MUTATIONS) {
      queuedMutations.decrementAndGet();
      return false;
    }
    mutations.add(mutation);
    return true;
  }

  private void processMutations(long now) {
    GrowthMutation first = mutations.peek();
    if (first == null || first.dueAt > now) {
      return;
    }
    long tick = AdaptApi.clock().tick();
    int attempts = MUTATION_BUDGET.take(tick, workFor(queuedMutations.get(), MUTATIONS_PER_TICK));
    int applied = 0;
    while (applied < attempts) {
      GrowthMutation next = mutations.peek();
      // Regions add to the queue meanwhile, so take the head again: a newer one is due even earlier.
      GrowthMutation mutation = next == null || next.dueAt > now ? null : mutations.poll();
      if (mutation == null) {
        MUTATION_BUDGET.refund(tick, attempts - applied);
        break;
      }
      queuedMutations.decrementAndGet();
      if (mutation.pulse.cancelled) {
        continue;
      }
      applied++;
      if (!AdaptApi.scheduler().runAt(mutation.location, () -> applyMutation(mutation))) {
        completeGrowthSample(mutation.pulse, 0);
      }
    }
  }

  private void applyMutation(GrowthMutation mutation) {
    PlayerRef p = mutation.pulse.player;
    if (mutation.pulse.cancelled) {
      return;
    }
    if ((AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(p)) || !p.isOnline()) {
      completeGrowthSample(mutation.pulse, 0);
      return;
    }

    PlayerProfile adaptPlayer = AdaptApi.players().find(p).orElse(null);
    if (adaptPlayer == null) {
      completeGrowthSample(mutation.pulse, 0);
      return;
    }

    BlockRef block = mutation.location.world().blockAt(mutation.location);
    if (!planner.grows(p, block.type())) {
      completeGrowthSample(mutation.pulse, 0);
      return;
    }
    if (HerbalismFidelity.realGrowth()) {
      applyRealGrowth(mutation, p, adaptPlayer, block);
      return;
    }
    BlockStateRef ageable = block.state();
    if (ageable.age() < 0 || ageable.age() >= ageable.maxAge() || !HerbalismGrowables.ageIsRipeness(block.type())
        || !mayGrow(owner, p, block)) {
      completeGrowthSample(mutation.pulse, 0);
      return;
    }

    int grown = 0;
    while (grown < mutation.increments) {
      BlockStateRef current = block.state();
      if (current.age() < 0
          || current.age() >= current.maxAge()
          || !payFood(p, adaptPlayer, mutation.foodCost)) {
        break;
      }
      block.setState(current.with("age", Integer.toString(current.age() + 1)), true);
      grown++;
    }

    if (grown <= 0) {
      completeGrowthSample(mutation.pulse, 0);
      return;
    }
    XpProvenance.recordBonemeal(block);
    BlockStateRef finalData = block.state();
    HerbalismGrowthAura.growFx(owner, p, block, finalData.age() >= 0 && finalData.age() >= finalData.maxAge());
    planner.grew(p, block, grown);
    completeGrowthSample(mutation.pulse, grown);
  }

  /** Takes one growth step's hunger; a pulse planned with no food cost grows free, with no food floor. */
  private boolean payFood(PlayerRef p, PlayerProfile adaptPlayer, double foodCost) {
    return foodCost <= 0D || owner.payHungerCost(p, "hunger", (int) Math.ceil(foodCost),
        () -> adaptPlayer.consumeFood(foodCost, planner.foodFloor(p)));
  }

  /** Pays for and gives random ticks to a growable block, so it grows by its own rules, modded crops included. */
  private void applyRealGrowth(GrowthMutation mutation, PlayerRef p, PlayerProfile adaptPlayer, BlockRef block) {
    BlockStateRef state = block.state();
    if ((state.age() >= 0 && state.age() >= state.maxAge()) || !mayGrow(owner, p, block)) {
      completeGrowthSample(mutation.pulse, 0);
      return;
    }
    int paid = 0;
    while (paid < mutation.increments && payFood(p, adaptPlayer, mutation.foodCost)) {
      paid++;
    }
    if (paid <= 0 || !HerbalismFidelity.grow(block, paid)) {
      completeGrowthSample(mutation.pulse, 0);
      return;
    }
    XpProvenance.recordBonemeal(block);
    HerbalismGrowthAura.growFx(owner, p, block, false);
    planner.grew(p, block, paid);
    completeGrowthSample(mutation.pulse, paid);
  }

  private void completeGrowthSample(GrowthPulse pulse, int grown) {
    if (grown > 0) {
      onGrown.accept(pulse.player, grown);
    }
    if (pulse.remaining.decrementAndGet() != 0) {
      return;
    }
    int queued = queuedCompletions.incrementAndGet();
    if (queued > MAX_QUEUED_COMPLETIONS) {
      queuedCompletions.decrementAndGet();
      pendingPulses.remove(pulse.player.uuid(), pulse);
      return;
    }
    completedPulses.add(pulse);
  }

  private void processCompletions() {
    int attempts = workFor(queuedCompletions.get(), COMPLETIONS_PER_TICK);
    for (int i = 0; i < attempts; i++) {
      GrowthPulse pulse = completedPulses.poll();
      if (pulse == null) {
        break;
      }
      queuedCompletions.decrementAndGet();
      if (!AdaptApi.scheduler().runEntity(pulse.player, () -> pendingPulses.remove(pulse.player.uuid(), pulse))) {
        pendingPulses.remove(pulse.player.uuid(), pulse);
      }
    }
  }

  private void queuePlayer(UUID id) {
    if (queuedPlayers.add(id)) {
      playerQueue.add(new PlayerCheck(nextCheckAt.getOrDefault(id, 0L), id));
    }
  }

  private static final class GrowthPulse {
    private final PlayerRef player;
    private final AtomicInteger remaining;
    private volatile boolean cancelled;

    private GrowthPulse(PlayerRef player, int samples) {
      this.player = player;
      this.remaining = new AtomicInteger(samples);
    }
  }

  private record PlayerCheck(long dueAt, UUID id) implements Comparable<PlayerCheck> {
    @Override
    public int compareTo(PlayerCheck other) {
      return Long.compare(dueAt, other.dueAt);
    }
  }

  private record GrowthSample(Loc location, double strength, double foodCost, boolean surfaceOnly, GrowthPulse pulse) {
  }

  private record GrowthMutation(Loc location, int increments, double foodCost, long dueAt, GrowthPulse pulse)
      implements Comparable<GrowthMutation> {
    @Override
    public int compareTo(GrowthMutation other) {
      return Long.compare(dueAt, other.dueAt);
    }
  }
}
