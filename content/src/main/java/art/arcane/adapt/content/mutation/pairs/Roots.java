package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.EntityWorldEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pins and dazes on creatures. A root holds a mob in place (no walking, no jumping, it can still turn and strike in
 * reach); a daze turns its AI off. Mobs only, never players, bosses or claimed creatures. Nothing is placed; both
 * end on expiry, death, unload and Adapt stop.
 */
public final class Roots {
  private static final int THORN_PERIOD_TICKS = 20;
  /** Set while a daze holds a mob unaware, so a mob saved mid-daze by a crash wakes when it loads again. */
  private static final DataKey<Byte> DAZED_MARK = DataKey.adapt("roots_dazed", DataCodecs.BYTE);
  private static final Map<UUID, Root> ROOTED = new ConcurrentHashMap<>();
  private static final Map<UUID, Daze> DAZED = new ConcurrentHashMap<>();

  private Roots() {
  }

  /**
   * Roots {@code target} for {@code ticks}. {@code thornDps} above 0 deals that much ability damage each second,
   * credited to {@code player}. A second root refreshes to the longer remaining time and the higher thorn damage, never
   * stacking. False for players (the caller applies its own slowness), bosses, claimed creatures, snare-immune kinds
   * and targets {@code player} may not hurt.
   */
  public static boolean apply(PairAbility<?> owner, LivingRef target, int ticks, PlayerRef player, double thornDps) {
    if (ticks <= 0 || !holdable(owner, target, player)) {
      return false;
    }
    long until = now() + ticks;
    Root held = ROOTED.get(target.uuid());
    if (held != null) {
      held.refresh(until, player, thornDps);
      return true;
    }
    Root root = new Root(target, Id.adapt("root/" + owner.getId().path()), until, player, thornDps);
    target.setTransientModifier(Attributes.MOVEMENT_SPEED,
        new AttributeMod(root.key, -1D, AttributeOperation.ADD_MULTIPLIED_TOTAL));
    root.jumpHeld = target.hasAttribute(Attributes.JUMP_STRENGTH)
        && target.setTransientModifier(Attributes.JUMP_STRENGTH,
        new AttributeMod(root.key, -1D, AttributeOperation.ADD_MULTIPLIED_TOTAL));
    ROOTED.put(target.uuid(), root);
    root.task = AdaptApi.scheduler().repeatEntity(target, root::tick, 1L, 1L, () -> endRoot(target.uuid(), root));
    root.hold();
    return true;
  }

  /**
   * Dazes {@code target} for {@code ticks}: it stands still and attacks nothing. Refreshes to the longer remaining time.
   * False where {@link #apply} refuses, for a creature without AI goals, and for a mob another ability already holds
   * unaware.
   */
  public static boolean daze(PairAbility<?> owner, LivingRef target, int ticks, PlayerRef player) {
    if (ticks <= 0 || !(target instanceof MobRef mob) || !holdable(owner, target, player)) {
      return false;
    }
    long until = now() + ticks;
    Daze held = DAZED.get(target.uuid());
    if (held != null) {
      held.until = Math.max(held.until, until);
      return true;
    }
    if (!mob.isAware()) {
      return false;
    }
    Daze daze = new Daze(mob, until);
    mob.setAware(false);
    mob.setTarget(null);
    mob.data().set(DAZED_MARK, (byte) 1);
    DAZED.put(target.uuid(), daze);
    daze.task = AdaptApi.scheduler().repeatEntity(target, daze::tick, 1L, 1L, () -> endDaze(target.uuid(), daze));
    return true;
  }

  public static boolean rooted(LivingRef target) {
    Root root = ROOTED.get(target.uuid());
    return root != null && root.until > now() && target.isValid() && !target.isDead();
  }

  public static boolean dazed(LivingRef target) {
    Daze daze = DAZED.get(target.uuid());
    return daze != null && daze.until > now() && target.isValid() && !target.isDead();
  }

  /** Ends any root and daze on {@code target} now. */
  public static void release(LivingRef target) {
    release(target.uuid());
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Watch());
    registrar.listener(new PairStateCleanup(Roots::forget, Roots::clear));
  }

  private static boolean holdable(PairAbility<?> owner, LivingRef target, PlayerRef player) {
    return !(target instanceof PlayerRef) && target.isValid() && !target.isDead() && !TargetRules.isBoss(target)
        && !TargetRules.claimed(target) && !HunterSnares.rootImmune(target)
        && TargetRules.harmable(owner, player, target);
  }

  private static long now() {
    return AdaptApi.clock().tick();
  }

  private static void release(UUID target) {
    Root root = ROOTED.get(target);
    if (root != null) {
      endRoot(target, root);
    }
    Daze daze = DAZED.get(target);
    if (daze != null) {
      endDaze(target, daze);
    }
  }

  private static void endRoot(UUID id, Root root) {
    if (!ROOTED.remove(id, root)) {
      return;
    }
    cancel(root.task);
    LivingRef target = root.target;
    if (target.isValid()) {
      target.removeModifier(Attributes.MOVEMENT_SPEED, root.key);
      target.removeModifier(Attributes.JUMP_STRENGTH, root.key);
    }
  }

  private static void endDaze(UUID id, Daze daze) {
    if (!DAZED.remove(id, daze)) {
      return;
    }
    cancel(daze.task);
    if (daze.mob.isValid()) {
      daze.mob.setAware(true);
      daze.mob.data().remove(DAZED_MARK);
    }
  }

  private static void cancel(@Nullable TaskHandle task) {
    if (task != null) {
      task.cancel();
    }
  }

  private static void forget(UUID player) {
    for (Root root : ROOTED.values()) {
      if (root.thornSource != null && root.thornSource.uuid().equals(player)) {
        root.thornDps = 0D;
      }
    }
  }

  private static void clear() {
    for (UUID target : List.copyOf(ROOTED.keySet())) {
      release(target);
    }
    for (UUID target : List.copyOf(DAZED.keySet())) {
      release(target);
    }
  }

  private static final class Root {
    private final LivingRef target;
    private final Id key;
    private volatile long until;
    private volatile @Nullable PlayerRef thornSource;
    private volatile double thornDps;
    private volatile boolean jumpHeld;
    private volatile @Nullable TaskHandle task;
    private int ticked;

    private Root(LivingRef target, Id key, long until, PlayerRef source, double thornDps) {
      this.target = target;
      this.key = key;
      this.until = until;
      this.thornSource = thornDps > 0D ? source : null;
      this.thornDps = Math.max(0D, thornDps);
    }

    private synchronized void refresh(long until, PlayerRef source, double dps) {
      this.until = Math.max(this.until, until);
      if (dps > thornDps) {
        thornDps = dps;
        thornSource = source;
      }
    }

    private void tick() {
      if (!target.isValid() || target.isDead() || now() >= until) {
        endRoot(target.uuid(), this);
        return;
      }
      hold();
      ticked++;
      PlayerRef source = thornSource;
      if (ticked % THORN_PERIOD_TICKS == 0 && thornDps > 0D && source != null && source.isOnline()) {
        AbilityDamage.deal(target, thornDps, source);
      }
    }

    private void hold() {
      Vec3 velocity = target.velocity();
      double up = jumpHeld ? velocity.y() : Math.min(0D, velocity.y());
      target.setVelocity(new Vec3(0D, up, 0D));
    }
  }

  private static final class Daze {
    private final MobRef mob;
    private volatile long until;
    private volatile @Nullable TaskHandle task;

    private Daze(MobRef mob, long until) {
      this.mob = mob;
      this.until = until;
    }

    private void tick() {
      if (!mob.isValid() || mob.isDead() || now() >= until) {
        endDaze(mob.uuid(), this);
      }
    }
  }

  /** Keeps held mobs from suffocating, ends holds with their creature and wakes a mob a crash left dazed. */
  public static final class Watch {
    @Handle(priority = EventPriority.LOW)
    public void on(EntityDamageEvent e) {
      if (e.cause() == DamageCause.SUFFOCATION && e.entity() instanceof LivingRef living && rooted(living)) {
        e.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(EntityDeathEvent e) {
      release(e.entity().uuid());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(EntityRemoveEvent e) {
      release(e.entity().uuid());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityWorldEvent e) {
      EntityRef entity = e.entity();
      if (e.phase() == EntityWorldEvent.Phase.REMOVE) {
        release(entity.uuid());
      } else if (entity instanceof MobRef mob && !DAZED.containsKey(mob.uuid()) && mob.data().has(DAZED_MARK)) {
        mob.data().remove(DAZED_MARK);
        mob.setAware(true);
      }
    }
  }
}
