package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.ToDoubleBiFunction;

/**
 * A radial smash shockwave that hurls nearby living entities away from the impact. Each target is checked on its own
 * thread, authorized on the smasher's thread, then pushed on its own thread again; at most 16 are affected.
 */
public final class KineticsShockwave {
  private static final int HARD_MAX_CANDIDATES = 32;
  private static final int HARD_MAX_AFFECTED = 16;
  private static final int HARD_MAX_TARGET_FX = 12;
  private static final long THROWN_KEEP_TICKS = 100L;
  private static final int THROWN_PRUNE_SIZE = 256;
  private static final Map<UUID, Thrown> THROWN = new ConcurrentHashMap<>();
  private static final Map<UUID, Smash> SMASHES = new ConcurrentHashMap<>();
  private static final Map<Id, ToDoubleBiFunction<PlayerRef, LivingRef>> DAMAGE = new ConcurrentHashMap<>();
  private static final Map<Id, BiConsumer<PlayerRef, LivingRef>> SMASH_LISTENERS = new ConcurrentHashMap<>();
  private static final ThreadLocal<Long> ACTIVE_SMASH = new ThreadLocal<>();
  private static final ThreadLocal<Integer> DECLARED_SMASHERS = ThreadLocal.withInitial(() -> 0);

  private final SimpleAdaptation<?> owner;

  public KineticsShockwave(SimpleAdaptation<?> owner) {
    this.owner = owner;
  }

  /** A shockwave's shape; {@code damage} is dealt by the player, and {@code onImpact} runs on each pushed target's thread. */
  public record Wave(PlayerRef player, Loc origin, double radius, double force, double damage, boolean hostilesOnly,
                     Consumer<LivingRef> onImpact) {
  }

  /** Who threw an entity and on which tick. */
  public record Thrown(UUID thrower, long tick) {
  }

  /** Per-target changes to one wave, applied on the target's thread. */
  public interface Shaping {
    Shaping NONE = new Shaping() {
    };

    /** The smash this wave's damage belongs to, 0 for none. */
    default long smashId() {
      return 0L;
    }

    default double damage(LivingRef target, double base) {
      return base;
    }

    default Vec3 push(LivingRef target, Vec3 base) {
      return base;
    }
  }

  private record Smash(long dispatchId, UUID target, long tick) {
  }

  public void release(Wave wave) {
    KineticsWindburst.burstFx(owner, wave.player(), wave.origin(), wave.radius());
    applyWave(wave);
  }

  /** Apply the push, damage and individual hits without adding Windburst over a skill's own launch cue. */
  public void applyWave(Wave wave) {
    applyWave(wave, Shaping.NONE, null);
  }

  /** As {@link #applyWave(Wave)}; {@code done} gets every thrown target once each candidate is settled. */
  public void applyWave(Wave wave, Shaping shaping, @Nullable Consumer<List<LivingRef>> done) {
    List<LivingRef> candidates = collectCandidates(wave);

    Batch batch = new Batch(wave, shaping, done);
    for (LivingRef target : candidates) {
      if (!batch.hasAffectedCapacity()) {
        break;
      }
      Step step = batch.step();
      hop(target, () -> inspectCandidateOwned(batch, step, target), step);
    }
    batch.settleOne();
  }

  /** Per-target multiplier on Comet's shockwave damage; players are excluded by the caller. */
  public static void contributeDamage(Id source, ToDoubleBiFunction<PlayerRef, LivingRef> multiplier) {
    DAMAGE.put(source, multiplier);
  }

  /** The product of every {@link #contributeDamage} multiplier for this target. */
  public static double damageMultiplier(PlayerRef player, LivingRef target) {
    double multiplier = 1D;
    for (ToDoubleBiFunction<PlayerRef, LivingRef> contribution : DAMAGE.values()) {
      double value = contribution.applyAsDouble(player, target);
      if (Double.isFinite(value) && value >= 0D) {
        multiplier *= value;
      }
    }
    return multiplier;
  }

  /** Who threw the entity and on which tick, when a wave or shove set its velocity in the last few seconds. */
  public static @Nullable Thrown thrown(UUID entity) {
    Thrown thrown = THROWN.get(entity);
    if (thrown != null && AdaptApi.clock().tick() - thrown.tick() > THROWN_KEEP_TICKS) {
      THROWN.remove(entity, thrown);
      return null;
    }
    return thrown;
  }

  static void recordThrow(UUID entity, UUID thrower) {
    long tick = AdaptApi.clock().tick();
    if (THROWN.size() >= THROWN_PRUNE_SIZE) {
      THROWN.values().removeIf((Thrown old) -> tick - old.tick() > THROWN_KEEP_TICKS);
    }
    THROWN.put(entity, new Thrown(thrower, tick));
  }

  /**
   * Notes a landed mace smash so {@link #smashOf} can tie its damage to it, and tells the smash listeners. Windburst and
   * Comet both call it; the second call for one dispatch does nothing.
   */
  public static void smashed(EntityAttemptSmashAttackEvent e, PlayerRef player) {
    Smash previous = SMASHES.get(player.uuid());
    if (previous != null && previous.dispatchId() == e.dispatchId()) {
      return;
    }
    SMASHES.put(player.uuid(), new Smash(e.dispatchId(), e.target().uuid(), AdaptApi.clock().tick()));
    if (!countsAsSmash(e)) {
      return;
    }
    for (BiConsumer<PlayerRef, LivingRef> listener : SMASH_LISTENERS.values()) {
      listener.accept(player, e.target());
    }
  }

  /** Whether {@code e} counts as a smash for smash listeners: a mace, or a smash posted inside {@link #asSmasher}. */
  public static boolean countsAsSmash(EntityAttemptSmashAttackEvent e) {
    return ItemKinds.isMace(e.weapon()) || DECLARED_SMASHERS.get() > 0;
  }

  /** Runs {@code post} so every smash it posts on this thread counts for smash listeners whatever the weapon. */
  public static <T> T asSmasher(Supplier<T> post) {
    DECLARED_SMASHERS.set(DECLARED_SMASHERS.get() + 1);
    try {
      return post.get();
    } finally {
      DECLARED_SMASHERS.set(DECLARED_SMASHERS.get() - 1);
    }
  }

  /** Fires after every landed smash on a creature that {@link #countsAsSmash}, on the smasher's thread. */
  public static void onSmash(Id key, BiConsumer<PlayerRef, LivingRef> listener) {
    SMASH_LISTENERS.put(key, listener);
  }

  /**
   * The dispatch id of the smash this damage belongs to: the smash hit itself, its Windburst and Comet wave damage and
   * pair area damage dealt inside {@link #during}.
   */
  public static OptionalLong smashOf(EntityDamageEvent e) {
    Long active = ACTIVE_SMASH.get();
    if (active != null) {
      return OptionalLong.of(active);
    }
    if (!(e instanceof EntityDamageByEntityEvent hit) || !(hit.damager() instanceof PlayerRef player)) {
      return OptionalLong.empty();
    }
    Smash smash = SMASHES.get(player.uuid());
    if (smash == null || !smash.target().equals(e.entity().uuid()) || AdaptApi.clock().tick() - smash.tick() > 1L) {
      return OptionalLong.empty();
    }
    return OptionalLong.of(smash.dispatchId());
  }

  /** Runs {@code damage} so every damage event it raises on this thread reads as part of the smash {@code smashId}. */
  public static void during(long smashId, Runnable damage) {
    Long previous = ACTIVE_SMASH.get();
    ACTIVE_SMASH.set(smashId);
    try {
      damage.run();
    } finally {
      if (previous == null) {
        ACTIVE_SMASH.remove();
      } else {
        ACTIVE_SMASH.set(previous);
      }
    }
  }

  private List<LivingRef> collectCandidates(Wave wave) {
    PlayerRef player = wave.player();
    Loc origin = wave.origin();
    double radius = wave.radius();
    List<LivingRef> candidates = new ArrayList<>(HARD_MAX_CANDIDATES);
    List<EntityRef> nearby = origin.world().entitiesIn(Box.around(origin.position(), radius, radius, radius),
        (EntityRef entity) -> entity instanceof LivingRef);
    for (EntityRef entity : nearby) {
      LivingRef candidate = (LivingRef) entity;
      if (candidate.uuid().equals(player.uuid()) || (wave.hostilesOnly() && !candidate.has(EntityTrait.MONSTER))) {
        continue;
      }
      candidates.add(candidate);
      if (candidates.size() >= HARD_MAX_CANDIDATES) {
        break;
      }
    }
    return candidates;
  }

  private static void hop(EntityRef entity, Runnable task, Step step) {
    if (!AdaptApi.scheduler().runEntity(entity, task, step::finish)) {
      step.finish();
    }
  }

  private void inspectCandidateOwned(Batch batch, Step step, LivingRef target) {
    if (!owner.isRuntimeRegistered() || !batch.hasAffectedCapacity()) {
      step.finish();
      return;
    }

    Loc targetLocation = validTargetLocation(batch, target);
    if (targetLocation == null) {
      step.finish();
      return;
    }

    boolean playerTarget = target instanceof PlayerRef;
    hop(batch.wave.player(), () -> authorizeCandidate(batch, step, target, targetLocation, playerTarget), step);
  }

  private void authorizeCandidate(Batch batch, Step step, LivingRef target, Loc targetLocation, boolean playerTarget) {
    PlayerRef player = batch.wave.player();
    if (!owner.isRuntimeRegistered() || !player.isOnline()) {
      step.finish();
      return;
    }

    boolean allowed = playerTarget ? owner.canPVP(player, targetLocation) : owner.canPVE(player, targetLocation);
    if (!allowed) {
      step.finish();
      return;
    }

    hop(target, () -> applyImpactOwned(batch, step, target), step);
  }

  private void applyImpactOwned(Batch batch, Step step, LivingRef target) {
    try {
      if (!owner.isRuntimeRegistered()) {
        return;
      }
      Loc targetLocation = validTargetLocation(batch, target);
      if (targetLocation == null || !batch.claimAffected()) {
        return;
      }

      double damage = batch.shaping.damage(target, batch.wave.damage());
      if (damage > 0D) {
        long smashId = batch.shaping.smashId();
        if (smashId != 0L) {
          during(smashId, () -> target.damage(damage, batch.wave.player()));
        } else {
          target.damage(damage, batch.wave.player());
        }
      }
      Vec3 away = targetLocation.position().subtract(batch.wave.origin().position()).normalize();
      Vec3 push = batch.shaping.push(target, away.multiply(batch.wave.force()));
      target.setVelocity(target.velocity().multiply(0.2D).add(push));
      recordThrow(target.uuid(), batch.playerId);
      batch.thrown.add(target);
      batch.wave.onImpact().accept(target);
      if (batch.claimTargetFx()) {
        KineticsWindburst.impactFx(owner, batch.wave.player(), targetLocation.add(0, 1, 0));
      }
    } finally {
      step.finish();
    }
  }

  private Loc validTargetLocation(Batch batch, LivingRef target) {
    if (!target.isValid() || target.isDead() || (target instanceof PlayerRef player && player.gameMode() == GameMode.SPECTATOR)
        || owner.isProtectedFriendly(null, target)) {
      return null;
    }
    UUID tamer = target.tameOwner();
    if (tamer != null && batch.playerId.equals(tamer)) {
      return null;
    }

    Loc location = target.location();
    if (!location.sameWorld(batch.wave.origin())) {
      return null;
    }

    double lengthSquared = location.position().subtract(batch.wave.origin().position()).lengthSquared();
    if (lengthSquared <= 0.0001D || lengthSquared > batch.radiusSquared) {
      return null;
    }
    return location;
  }

  /** One candidate's walk through the threads; it settles once whichever way it ends. */
  private static final class Step {
    private final Batch batch;
    private final AtomicBoolean finished = new AtomicBoolean();

    private Step(Batch batch) {
      this.batch = batch;
    }

    private void finish() {
      if (finished.compareAndSet(false, true)) {
        batch.settleOne();
      }
    }
  }

  private static final class Batch {
    private final Wave wave;
    private final Shaping shaping;
    private final @Nullable Consumer<List<LivingRef>> done;
    private final UUID playerId;
    private final double radiusSquared;
    private final AtomicInteger affected = new AtomicInteger();
    private final AtomicInteger targetFx = new AtomicInteger();
    private final AtomicInteger pending = new AtomicInteger(1);
    private final List<LivingRef> thrown = Collections.synchronizedList(new ArrayList<>());

    private Batch(Wave wave, Shaping shaping, @Nullable Consumer<List<LivingRef>> done) {
      this.wave = wave;
      this.shaping = shaping;
      this.done = done;
      playerId = wave.player().uuid();
      radiusSquared = wave.radius() * wave.radius();
    }

    private Step step() {
      pending.incrementAndGet();
      return new Step(this);
    }

    private void settleOne() {
      if (pending.decrementAndGet() == 0 && done != null) {
        List<LivingRef> result;
        synchronized (thrown) {
          result = List.copyOf(thrown);
        }
        done.accept(result);
      }
    }

    private boolean hasAffectedCapacity() {
      return affected.get() < HARD_MAX_AFFECTED;
    }

    private boolean claimAffected() {
      return claim(affected, HARD_MAX_AFFECTED);
    }

    private boolean claimTargetFx() {
      return claim(targetFx, HARD_MAX_TARGET_FX);
    }

    private static boolean claim(AtomicInteger counter, int limit) {
      int current = counter.get();
      while (current < limit) {
        if (counter.compareAndSet(current, current + 1)) {
          return true;
        }
        current = counter.get();
      }
      return false;
    }
  }
}
