package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

/**
 * The blood nova a corpse releases: hostile mobs around it take flat damage plus a share of the corpse's maximum
 * health. Novas are queued and drained a few per tick, targets are snapshotted on their own threads and authorized on
 * the owner's, and a mob hit by a nova cannot detonate another one for a while unless the settings allow the chain
 * to reach that generation.
 */
public final class TragoulNova {
  public static final double MAX_RADIUS = 16D;
  private static final int HARD_MAX_NOVA_TARGETS = 16;
  private static final int HARD_MAX_NOVA_CANDIDATES = 32;
  private static final int MAX_NOVAS_PER_TICK = 8;
  private static final int MAX_PENDING_NOVAS = 256;
  public static final DataKey<Long> NOVA_KEY = DataKey.adapt("tragoul_nova_stamp", DataCodecs.LONG);
  /** Chain generation of the nova that stamped {@link #NOVA_KEY}; absent for a first-generation nova. */
  private static final DataKey<Integer> NOVA_DEPTH_KEY = DataKey.adapt("tragoul_nova_depth", DataCodecs.INT);
  /** Damage factor a dying mob's own nova bursts at; several stamps multiply. */
  public static final DataKey<Double> SCALE_KEY = DataKey.adapt("tragoul_nova_scale", DataCodecs.DOUBLE);
  /** Set on a dying mob whose own nova another ability has taken over; it never bursts. */
  public static final DataKey<Boolean> HELD_KEY = DataKey.adapt("tragoul_nova_held", DataCodecs.BOOLEAN);
  /** Blocks added to a dying mob's own nova radius; several stamps add up. */
  public static final DataKey<Double> RADIUS_BONUS_KEY = DataKey.adapt("tragoul_nova_radius_bonus", DataCodecs.DOUBLE);

  private final Adaptation<?> adaptation;
  private final Settings settings;
  private final BiConsumer<PlayerRef, List<LivingRef>> onDetonated;
  private final ConcurrentLinkedQueue<NovaPlan> pendingNovas = new ConcurrentLinkedQueue<>();
  private final AtomicInteger pendingNovaCount = new AtomicInteger();
  private final AtomicBoolean novaDrainScheduled = new AtomicBoolean();

  /** The owning adaptation's tuning, read when a nova is planned. */
  public interface Settings {
    boolean ignorePassiveMobs();

    long chainSuppressionMillis();

    int maxTargets();

    double radius(int level);

    double damage(int level, double victimMaxHealth);

    /** Nova generations a nova-stamped corpse of {@code owner}'s may still chain through; 0 keeps every stamped corpse suppressed. */
    default int chainDepth(PlayerRef owner) {
      return 0;
    }

    /** The plague {@code corpse} carries for {@code owner}, read before it detonates; none by default. */
    default Affliction affliction(LivingRef corpse, PlayerRef owner) {
      return Affliction.NONE;
    }

    /** Runs on the corpse's thread once its nova will burst, before any target is picked. */
    default void beforeBurst(PlayerRef owner, LivingRef corpse) {
    }

    /** Runs on the owner's thread as each nova is queued; {@code echo} as given to {@link #requestAt}. */
    default void planned(PlayerRef owner, Loc at, double radius, double damage, boolean echo) {
    }

    /** Damage added to one target, on the target's thread, past {@link #damage}; {@code corpse} is null for a spot burst. */
    default double extraDamage(PlayerRef owner, @Nullable LivingRef corpse, LivingRef target) {
      return 0D;
    }

    /** Runs on the owner's thread with the mobs a nova from {@code corpse} damaged; null for a spot burst. */
    default void struck(PlayerRef owner, @Nullable LivingRef corpse, List<LivingRef> hits) {
    }
  }

  /** The plague a detonating corpse carried, which veins its blood splash. */
  public enum Affliction {
    NONE,
    POISON,
    WITHER
  }

  /** {@code onDetonated} runs on the owner's thread with the mobs a nova damaged. */
  public TragoulNova(Adaptation<?> adaptation, Settings settings, BiConsumer<PlayerRef, List<LivingRef>> onDetonated) {
    this.adaptation = adaptation;
    this.settings = settings;
    this.onDetonated = onDetonated;
  }

  /** Detonates {@code victim}'s corpse for {@code owner}; {@code servant} tints the nova for a servant's kill. */
  public void request(PlayerRef owner, LivingRef victim, boolean servant) {
    if (owner == null || victim == null || adaptation.ownerLevel(owner.uuid()) <= 0) {
      return;
    }
    NovaSourceSnapshot source = captureSourceOwned(owner, victim);
    if (source != null) {
      settings.beforeBurst(owner, victim);
      AdaptApi.scheduler().runEntity(owner, () -> prepareNovaOwnerOwned(owner, source, servant));
    }
  }

  /**
   * Bursts a nova at {@code at} with a set {@code radius}, at most {@link #MAX_RADIUS}, and {@code damage}, under the
   * same target cap, protection checks and per-mob chain lockout as a corpse's. Call on the owner's thread.
   */
  public void requestAt(PlayerRef owner, Loc at, double radius, double damage, boolean echo) {
    requestAt(owner, at, radius, damage, echo, true);
  }

  /** As above; with {@code paid} false the burst grants the owner nothing: {@code onDetonated} is not told of its hits. */
  public void requestAt(PlayerRef owner, Loc at, double radius, double damage, boolean echo, boolean paid) {
    if (owner == null || at == null || !owner.isOnline() || adaptation.getActiveLevel(owner) <= 0 || !(damage > 0D)
        || !(radius > 0D) || !adaptation.canPVE(owner, at)) {
      return;
    }
    plan(owner, at, Math.min(MAX_RADIUS, radius), damage, false, 1, Affliction.NONE, null, echo, paid);
  }

  private NovaSourceSnapshot captureSourceOwned(PlayerRef owner, LivingRef victim) {
    if (Boolean.TRUE.equals(victim.data().get(HELD_KEY))) {
      return null;
    }
    long now = System.currentTimeMillis();
    Long novaStamp = victim.data().get(NOVA_KEY);
    int depth = 0;
    if (isSuppressed(novaStamp, now, settings.chainSuppressionMillis())) {
      Integer stampedDepth = victim.data().get(NOVA_DEPTH_KEY);
      depth = stampedDepth == null ? 1 : stampedDepth;
      if (!chains(depth, settings.chainDepth(owner))) {
        return null;
      }
    }

    double attributeMaxHealth = victim.attributeValue(Attributes.MAX_HEALTH);
    double maxHealth = Double.isNaN(attributeMaxHealth) ? 20D : attributeMaxHealth;
    ProtectionSnapshot protection = captureProtectionOwned(victim);
    Double scale = victim.data().get(SCALE_KEY);
    Double radiusBonus = victim.data().get(RADIUS_BONUS_KEY);
    return new NovaSourceSnapshot(victim, victim.location(), maxHealth,
        victim instanceof PlayerRef, protection.protectedFriendly(), protection.tameOwnerId(), depth,
        settings.affliction(victim, owner), scale == null ? 1D : Math.max(0D, scale),
        radiusBonus == null ? 0D : Math.max(0D, radiusBonus));
  }

  /** Whether a suppressed corpse stamped by a generation {@code depth} nova may detonate under a cap of {@code maxDepth}. */
  static boolean chains(int depth, int maxDepth) {
    return depth <= maxDepth;
  }

  static boolean isSuppressed(Long novaStamp, long now, long suppressionMillis) {
    return novaStamp != null && now - novaStamp < Math.max(0L, suppressionMillis);
  }

  static boolean isNovaTarget(EntityRef entity) {
    return entity instanceof LivingRef && entity.has(EntityTrait.ENEMY);
  }

  private void prepareNovaOwnerOwned(PlayerRef owner, NovaSourceSnapshot source, boolean servant) {
    if (!owner.isOnline()) {
      return;
    }

    int level = adaptation.getActiveLevel(owner);
    if (level <= 0 || !canDamageSnapshotOwned(owner, source.player(), source.protectedFriendly(),
        source.tameOwnerId(), source.location())) {
      return;
    }
    double radius = Math.min(MAX_RADIUS, settings.radius(level) + source.radiusBonus());
    double damage = settings.damage(level, source.maxHealth()) * source.scale();
    if (damage > 0D) {
      plan(owner, source.location(), radius, damage, servant, source.depth() + 1, source.affliction(), source.corpse(),
          false, true);
    }
  }

  private void plan(PlayerRef owner, Loc at, double radius, double damage, boolean servant, int generation,
                    Affliction affliction, @Nullable LivingRef corpse, boolean echo, boolean paid) {
    int maxTargets = Math.min(HARD_MAX_NOVA_TARGETS, Math.max(1, settings.maxTargets()));
    int candidateLimit = Math.min(HARD_MAX_NOVA_CANDIDATES, maxTargets * 2);
    enqueueNova(new NovaPlan(owner, at, radius, damage, maxTargets, candidateLimit, servant, generation, affliction,
        corpse, paid));
    settings.planned(owner, at, radius, damage, echo);
  }

  private void enqueueNova(NovaPlan plan) {
    if (pendingNovaCount.incrementAndGet() > MAX_PENDING_NOVAS) {
      pendingNovaCount.decrementAndGet();
      return;
    }
    pendingNovas.add(plan);
    scheduleNovaDrain();
  }

  private void scheduleNovaDrain() {
    if (novaDrainScheduled.compareAndSet(false, true)) {
      AdaptApi.scheduler().runGlobal(this::drainNovas, 1);
    }
  }

  private void drainNovas() {
    int drained = 0;
    while (drained < MAX_NOVAS_PER_TICK) {
      NovaPlan plan = pendingNovas.poll();
      if (plan == null) {
        break;
      }
      pendingNovaCount.decrementAndGet();
      AdaptApi.scheduler().runAt(plan.source(), () -> collectCandidatesOwned(plan));
      drained++;
    }
    novaDrainScheduled.set(false);
    if (!pendingNovas.isEmpty()) {
      scheduleNovaDrain();
    }
  }

  private void collectCandidatesOwned(NovaPlan plan) {
    TragoulCorpseExplosion.novaFx(adaptation, plan.source(), plan.radius(), plan.servant(), plan.affliction(), plan.owner());
    List<LivingRef> candidates = new ArrayList<>(plan.candidateLimit());
    Loc source = plan.source();
    double radius = plan.radius();
    for (EntityRef entity : source.world().nearbyEntities(source.position(), radius, radius, radius)) {
      if (!isNovaTarget(entity) || !AdaptationDamageTargets.allows(entity, settings.ignorePassiveMobs())) {
        continue;
      }
      candidates.add((LivingRef) entity);
      if (candidates.size() >= plan.candidateLimit()) {
        break;
      }
    }

    if (candidates.isEmpty()) {
      return;
    }

    NovaBatch batch = new NovaBatch(plan, candidates.size());
    for (LivingRef candidate : candidates) {
      if (!AdaptApi.scheduler().runEntity(candidate, () -> batch.complete(captureTargetOwned(candidate)))) {
        batch.complete(null);
      }
    }
    batch.armTimeout();
  }

  private NovaTargetSnapshot captureTargetOwned(LivingRef target) {
    if (!target.isValid() || target.isDead()
        || !AdaptationDamageTargets.allows(target, settings.ignorePassiveMobs())) {
      return null;
    }
    Loc location = target.location();
    ProtectionSnapshot protection = captureProtectionOwned(target);
    return new NovaTargetSnapshot(target, location, protection.protectedFriendly(), protection.tameOwnerId(), target.type(), !AdaptationDamageTargets.allows(target, true));
  }

  private ProtectionSnapshot captureProtectionOwned(LivingRef target) {
    if (target.isInvulnerable() || Integrations.isShielded(target)
        || Minions.isMinion(target)) {
      return new ProtectionSnapshot(true, null);
    }
    if (target.has(EntityTrait.TAMEABLE)) {
      UUID tamer = target.tameOwner();
      if (tamer != null) {
        return new ProtectionSnapshot(false, tamer);
      }
    }
    return new ProtectionSnapshot(false, null);
  }

  private void completeBatchOwnerOwned(NovaBatch batch) {
    NovaPlan plan = batch.plan();
    PlayerRef owner = plan.owner();
    if (!owner.isOnline() || adaptation.getActiveLevel(owner) <= 0) {
      return;
    }

    List<NovaTargetSnapshot> selected = new ArrayList<>(plan.maxTargets());
    for (NovaTargetSnapshot target : batch.targets()) {
      if (adaptation.preference(owner, TragoulPreferences.TARGETS).accepts(target.type())
          && (!adaptation.preferenceEnabled(owner, TragoulPreferences.PASSIVE) || !target.passive())
          && canDamageSnapshotOwned(owner, false, target.protectedFriendly(), target.tameOwnerId(), target.location())) {
        selected.add(target);
        if (selected.size() >= plan.maxTargets()) {
          break;
        }
      }
    }
    if (selected.isEmpty()) {
      return;
    }

    long now = System.currentTimeMillis();
    NovaApplicationBatch application = new NovaApplicationBatch(plan, selected.size());
    for (NovaTargetSnapshot target : selected) {
      if (!AdaptApi.scheduler().runEntity(target.entity(), () -> applyNovaTargetOwned(application, target, now))) {
        application.complete();
      }
    }
    application.armTimeout();
  }

  private void applyNovaTargetOwned(NovaApplicationBatch application, NovaTargetSnapshot target, long now) {
    LivingRef enemy = target.entity();
    if (!enemy.isValid() || enemy.isDead()
        || !AdaptationDamageTargets.allows(enemy, settings.ignorePassiveMobs())) {
      application.complete();
      return;
    }

    Long previousStamp = enemy.data().get(NOVA_KEY);
    Integer previousDepth = enemy.data().get(NOVA_DEPTH_KEY);
    int previousNoDamageTicks = enemy.noDamageTicks();
    double healthBefore = enemy.health() + enemy.absorption();
    enemy.data().set(NOVA_KEY, now);
    stampDepth(enemy, application.plan().generation() > 1 ? application.plan().generation() : null);
    double damage = application.plan().damage()
        + Math.max(0D, settings.extraDamage(application.plan().owner(), application.plan().corpse(), enemy));
    AbilityDamage.deal(enemy, damage, application.plan().owner());
    double healthAfter = enemy.isDead() ? 0D : enemy.health() + enemy.absorption();
    boolean successful = healthAfter < healthBefore;
    if (!successful) {
      enemy.setNoDamageTicks(previousNoDamageTicks);
      if (previousStamp == null) {
        enemy.data().remove(NOVA_KEY);
      } else {
        enemy.data().set(NOVA_KEY, previousStamp);
      }
      stampDepth(enemy, previousDepth);
      application.complete();
      return;
    }

    TragoulCorpseExplosion.novaHitFx(adaptation, enemy, application.plan().source(), application.plan().owner());
    application.hit(enemy);
  }

  private void finishNovaApplicationOwnerOwned(NovaApplicationBatch application) {
    NovaPlan plan = application.plan();
    PlayerRef owner = plan.owner();
    List<LivingRef> hits = application.hits();
    if (!owner.isOnline() || adaptation.getActiveLevel(owner) <= 0 || hits.isEmpty()) {
      return;
    }
    if (plan.paid()) {
      onDetonated.accept(owner, hits);
    }
    settings.struck(owner, plan.corpse(), hits);
  }

  private static void stampDepth(LivingRef enemy, Integer depth) {
    if (depth != null) {
      enemy.data().set(NOVA_DEPTH_KEY, depth);
    } else if (enemy.data().has(NOVA_DEPTH_KEY)) {
      enemy.data().remove(NOVA_DEPTH_KEY);
    }
  }

  private boolean canDamageSnapshotOwned(PlayerRef owner, boolean player, boolean protectedFriendly,
                                         UUID tameOwnerId, Loc target) {
    if (protectedFriendly || owner.uuid().equals(tameOwnerId)) {
      return false;
    }
    return player ? adaptation.canPVP(owner, target) : adaptation.canPVE(owner, target);
  }

  private record ProtectionSnapshot(boolean protectedFriendly, UUID tameOwnerId) {
  }

  private record NovaSourceSnapshot(LivingRef corpse, Loc location, double maxHealth, boolean player,
                                    boolean protectedFriendly, UUID tameOwnerId, int depth, Affliction affliction,
                                    double scale, double radiusBonus) {
  }

  private record NovaTargetSnapshot(LivingRef entity, Loc location, boolean protectedFriendly,
                                    UUID tameOwnerId, Id type, boolean passive) {
  }

  private record NovaPlan(PlayerRef owner, Loc source, double radius, double damage,
                          int maxTargets, int candidateLimit, boolean servant, int generation,
                          Affliction affliction, @Nullable LivingRef corpse, boolean paid) {
  }

  private final class NovaBatch {
    private final NovaPlan plan;
    private final ConcurrentLinkedQueue<NovaTargetSnapshot> targets = new ConcurrentLinkedQueue<>();
    private final AtomicInteger remaining;
    private final AtomicBoolean dispatched = new AtomicBoolean();

    private NovaBatch(NovaPlan plan, int remaining) {
      this.plan = plan;
      this.remaining = new AtomicInteger(remaining);
    }

    private NovaPlan plan() {
      return plan;
    }

    private ConcurrentLinkedQueue<NovaTargetSnapshot> targets() {
      return targets;
    }

    private void complete(NovaTargetSnapshot target) {
      if (target != null) {
        targets.add(target);
      }
      if (remaining.decrementAndGet() == 0) {
        dispatch();
      }
    }

    private void armTimeout() {
      AdaptApi.scheduler().runEntity(plan.owner(), this::dispatch, 10);
    }

    private void dispatch() {
      if (dispatched.compareAndSet(false, true)) {
        AdaptApi.scheduler().runEntity(plan.owner(), () -> completeBatchOwnerOwned(this));
      }
    }
  }

  private final class NovaApplicationBatch {
    private final NovaPlan plan;
    private final AtomicInteger remaining;
    private final ConcurrentLinkedQueue<LivingRef> hits = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean dispatched = new AtomicBoolean();

    private NovaApplicationBatch(NovaPlan plan, int remaining) {
      this.plan = plan;
      this.remaining = new AtomicInteger(remaining);
    }

    private NovaPlan plan() {
      return plan;
    }

    private List<LivingRef> hits() {
      return List.copyOf(hits);
    }

    private void hit(LivingRef enemy) {
      hits.add(enemy);
      complete();
    }

    private void complete() {
      if (remaining.decrementAndGet() == 0) {
        dispatch();
      }
    }

    private void armTimeout() {
      AdaptApi.scheduler().runEntity(plan.owner(), this::dispatch, 10);
    }

    private void dispatch() {
      if (dispatched.compareAndSet(false, true)) {
        AdaptApi.scheduler().runEntity(plan.owner(), () -> finishNovaApplicationOwnerOwned(this));
      }
    }
  }
}
