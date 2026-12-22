package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismBeeShepherd;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityBreedEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Bees an ability calls up for a moment: the wild bees nearby first, then bees conjured out of a plant. A conjured bee
 * carries a tag with its expiry, is not saved with its chunk, cannot be hurt, and goes when its time is up, when its
 * player leaves or when Adapt stops; {@link Guard} keeps it from targeting players, breeding or being fed or leashed,
 * and removes one seen past its expiry, such as one leaving a hive. Other bee abilities skip conjured bees through
 * {@link #isSummoned}.
 */
public final class SummonedBees {
  /** Most conjured bees one player has alive at once. */
  public static final int MAX_PER_PLAYER = 8;
  private static final Id BEE = Id.minecraft("bee");
  private static final DataKey<Long> EXPIRES = DataKey.of(Id.adapt("summoned_bee_expires"), DataCodecs.LONG);
  private static final double RISE = 0.6D;
  private static final long MILLIS_PER_TICK = 50L;
  private static final Id POISON = Id.minecraft("poison");
  private static final int POISON_TICKS = 200;
  private static final long WATCH_TICKS = 20L;
  private static final double FOLLOW_DISTANCE = 6D;
  private static final double FOLLOW_SPEED = 1.2D;
  private static final Map<UUID, Set<MobRef>> CONJURED = new ConcurrentHashMap<>();
  private static final Map<UUID, Set<MobRef>> BOUND = new ConcurrentHashMap<>();
  private static final Map<UUID, Sic> SICCED = new ConcurrentHashMap<>();

  private SummonedBees() {
  }

  /** Whether the entity is a bee conjured by an ability rather than a wild one. */
  public static boolean isSummoned(EntityRef entity) {
    return BEE.equals(entity.type()) && entity.data().has(EXPIRES);
  }

  /**
   * Up to {@code wanted} bees for the player: wild bees within {@code wildReach} of the player that have no target and
   * that the player may interact with go first, and the rest rise from {@code plant} when it is set, within the
   * player's {@link #MAX_PER_PLAYER}. Conjured bees go after {@code lifeTicks}. Empty when none answer.
   */
  public static List<MobRef> muster(PlayerRef player, @Nullable BlockRef plant, double wildReach, int wanted,
                                    int lifeTicks) {
    List<MobRef> bees = new ArrayList<>();
    if (wanted <= 0) {
      return bees;
    }
    if (wildReach > 0D) {
      for (EntityRef near : player.nearbyEntities(wildReach, wildReach, wildReach)) {
        if (bees.size() >= wanted) {
          break;
        }
        if (near instanceof MobRef bee && HerbalismBeeShepherd.isBee(bee) && bee.isValid() && !bee.isDead()
            && bee.target() == null && !isSummoned(bee) && ProtectionProbes.attemptEntityInteract(player, bee)) {
          bees.add(bee);
        }
      }
    }
    if (plant == null) {
      return bees;
    }
    Set<MobRef> owned = CONJURED.computeIfAbsent(player.uuid(), (UUID id) -> ConcurrentHashMap.newKeySet());
    owned.removeIf((MobRef bee) -> !bee.isValid() || bee.isDead());
    int summons = Math.min(wanted - bees.size(), MAX_PER_PLAYER - owned.size());
    Loc rise = plant.center().add(0D, RISE, 0D);
    long expires = System.currentTimeMillis() + lifeTicks * MILLIS_PER_TICK;
    for (int i = 0; i < summons; i++) {
      EntityRef spawned = rise.world().spawn(BEE, rise, (EntityRef entity) -> {
        entity.setPersistent(false);
        entity.setInvulnerable(true);
        entity.data().set(EXPIRES, expires);
        if (entity instanceof LivingRef living) {
          living.setRemoveWhenFarAway(true);
        }
      });
      if (!(spawned instanceof MobRef bee)) {
        if (spawned != null) {
          spawned.remove();
        }
        break;
      }
      owned.add(bee);
      bees.add(bee);
      AdaptApi.scheduler().runEntity(bee, () -> {
        owned.remove(bee);
        bee.remove();
      }, lifeTicks, () -> owned.remove(bee));
    }
    return bees;
  }

  /**
   * Sends {@code bees} at {@code target}; each stings at most {@code stings} times and keeps its stinger, then calms
   * down, a conjured one going away. A bee that loses the target stops the same way. Claimed targets, players
   * included, are refused.
   */
  public static void sic(List<MobRef> bees, LivingRef target, int stings) {
    if (stings <= 0 || !target.isValid() || target.isDead() || TargetRules.claimed(target)) {
      return;
    }
    for (MobRef bee : bees) {
      if (!bee.isValid() || bee.isDead() || !HerbalismBeeShepherd.isBee(bee)) {
        continue;
      }
      Sic sic = new Sic(target.uuid(), stings);
      SICCED.put(bee.uuid(), sic);
      AdaptApi.scheduler().runEntity(bee, () -> bee.setTarget(target));
      AtomicReference<TaskHandle> watch = new AtomicReference<>();
      watch.set(AdaptApi.scheduler().repeatEntity(bee, () -> {
        if (SICCED.get(bee.uuid()) != sic) {
          cancel(watch);
        } else if (!target.isValid() || target.isDead() || bee.target() == null
            || !target.uuid().equals(bee.target().uuid())) {
          calm(bee);
          cancel(watch);
        }
      }, WATCH_TICKS, WATCH_TICKS, () -> SICCED.remove(bee.uuid(), sic)));
    }
  }

  /**
   * Makes a wild bee the owner's kept bee, with no life timer, while the owner has fewer than {@code cap}: it follows
   * them, never breeds, drops nothing, never targets players unprompted, and is gone when they leave or Adapt stops.
   * Null when the bee is not a free wild bee, the owner may not interact with it, or the cap is reached.
   */
  public static @Nullable MobRef bind(PlayerRef owner, MobRef bee, int cap) {
    if (!HerbalismBeeShepherd.isWildBee(bee) || !bee.isValid() || bee.isDead() || bee.tameOwner() != null
        || !ProtectionProbes.attemptEntityInteract(owner, bee)) {
      return null;
    }
    Set<MobRef> kept = BOUND.computeIfAbsent(owner.uuid(), (UUID id) -> ConcurrentHashMap.newKeySet());
    kept.removeIf((MobRef held) -> !held.isValid() || held.isDead());
    if (kept.size() >= cap) {
      return null;
    }
    bee.setPersistent(false);
    bee.setRemoveWhenFarAway(false);
    bee.data().set(EXPIRES, Long.MAX_VALUE);
    bee.setTarget(null);
    kept.add(bee);
    AtomicReference<TaskHandle> follow = new AtomicReference<>();
    follow.set(AdaptApi.scheduler().repeatEntity(bee, () -> {
      if (!kept.contains(bee) || !owner.isOnline()) {
        cancel(follow);
        return;
      }
      if (SICCED.containsKey(bee.uuid())) {
        return;
      }
      Loc at = owner.location();
      if (!at.sameWorld(bee.location()) || at.distanceSquared(bee.location()) > FOLLOW_DISTANCE * FOLLOW_DISTANCE) {
        bee.pathTo(at.add(0D, 1.5D, 0D), FOLLOW_SPEED);
      }
    }, WATCH_TICKS, WATCH_TICKS, () -> kept.remove(bee)));
    return bee;
  }

  /** Removes every conjured and kept bee of the player. */
  public static void forget(UUID player) {
    Set<MobRef> owned = CONJURED.remove(player);
    if (owned != null) {
      owned.forEach(SummonedBees::dismiss);
    }
    Set<MobRef> kept = BOUND.remove(player);
    if (kept != null) {
      kept.forEach(SummonedBees::dismiss);
    }
  }

  /** Removes every conjured and kept bee. */
  public static void clear() {
    for (UUID player : List.copyOf(CONJURED.keySet())) {
      forget(player);
    }
    for (UUID player : List.copyOf(BOUND.keySet())) {
      forget(player);
    }
    SICCED.clear();
  }

  /** Ends a bee's sic: it drops its target, and a conjured one goes away. */
  private static void calm(MobRef bee) {
    SICCED.remove(bee.uuid());
    bee.setTarget(null);
    AdaptApi.platform().host().animals().forgetAggro(bee);
    for (Set<MobRef> owned : CONJURED.values()) {
      if (owned.remove(bee)) {
        bee.remove();
        return;
      }
    }
  }

  private static void cancel(AtomicReference<TaskHandle> task) {
    TaskHandle handle = task.get();
    if (handle != null) {
      handle.cancel();
    }
  }

  private static void dismiss(MobRef bee) {
    if (bee.isValid()) {
      AdaptApi.scheduler().runEntity(bee, bee::remove);
    }
  }

  private static boolean expired(EntityRef entity) {
    if (!BEE.equals(entity.type())) {
      return false;
    }
    Long expires = entity.data().get(EXPIRES);
    return expires != null && expires <= System.currentTimeMillis();
  }

  /** A bee sent at a target and the stings it has left. */
  private static final class Sic {
    private final UUID target;
    private final AtomicInteger stings;

    private Sic(UUID target, int stings) {
      this.target = target;
      this.stings = new AtomicInteger(stings);
    }
  }

  /** The rules every conjured and kept bee lives by, registered once alongside the abilities that call them up. */
  public static final class Guard {
    /**
     * A sicced bee's own sting is replaced by the same damage and poison dealt as ability damage, so the bee never
     * marks itself stung and loses its stinger, and its budget is counted.
     */
    @Handle(priority = EventPriority.LOWEST)
    public void on(EntityDamageByEntityEvent e) {
      if (AbilityDamage.dealing() || !(e.damager() instanceof MobRef bee) || !(e.entity() instanceof LivingRef target)) {
        return;
      }
      Sic sic = SICCED.get(bee.uuid());
      if (sic == null || !sic.target.equals(target.uuid())) {
        return;
      }
      double damage = e.damage();
      e.setCancelled(true);
      AbilityDamage.repeat(target, damage, bee);
      target.addEffect(EffectInstance.of(POISON, POISON_TICKS, 0));
      if (sic.stings.decrementAndGet() <= 0) {
        AdaptApi.scheduler().runEntity(bee, () -> calm(bee));
      }
    }

    @Handle(priority = EventPriority.HIGHEST)
    public void on(EntityDeathEvent e) {
      if (isSummoned(e.entity())) {
        DeathLoot.clear(e);
      }
    }

    @Handle(priority = EventPriority.HIGHEST)
    public void on(EntityTargetEvent e) {
      if (e.target() instanceof PlayerRef && isSummoned(e.entity())) {
        e.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.HIGHEST)
    public void on(CreatureSpawnEvent e) {
      if (expired(e.entity())) {
        e.setCancelled(true);
        e.entity().remove();
      }
    }

    @Handle(priority = EventPriority.HIGHEST)
    public void on(EntityBreedEvent e) {
      if (isSummoned(e.mother()) || isSummoned(e.father())) {
        e.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.HIGHEST)
    public void on(PlayerInteractEntityEvent e) {
      if (isSummoned(e.clicked())) {
        e.setCancelled(true);
      }
    }
  }
}
