package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * An iron golem a pair raises for a while. It is never bound, so it takes no roster or cap slot, drops nothing and gives no XP.
 * It is saved with no world, so an unload or a restart drops it, and one found marked after a crash is removed when it loads.
 */
public final class TemporaryGolem {
  private static final DataKey<String> MARKER = DataKey.of(Id.of("adapt", "temporary_golem"), DataCodecs.STRING);
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  private static final int CHECK_TICKS = 20;
  private static final double FOLLOW_SPEED = 1.1D;
  private static final double FOLLOW_FROM = 8D;
  private static final double FOLLOW_TO = 3D;
  private static final Map<UUID, Temporary> LIVE = new ConcurrentHashMap<>();

  private TemporaryGolem() {
  }

  /**
   * Raises a temporary iron golem beside {@code at} with {@code health} maximum health and {@code attack} damage. A
   * {@link GolemCoreType#GUARDIAN} golem follows its owner and keeps the vanilla iron golem's defence of the player. It is removed after {@code lifeMillis},
   * or when the owner quits, dies or changes world. Null when the world refuses the spawn.
   */
  public static @Nullable MobRef spawn(PlayerRef owner, Loc at, double health, double attack, long lifeMillis, GolemCoreType behaviour) {
    if (owner == null || at == null || at.world() == null || !(health > 0D) || lifeMillis < 1L) {
      return null;
    }
    AtomicReference<MobRef> raised = new AtomicReference<>();
    EntityRef spawned = at.world().spawn(IRON_GOLEM, at, (EntityRef entity) -> {
      if (!(entity instanceof MobRef golem)) {
        return;
      }
      golem.data().set(MARKER, owner.uuid().toString());
      golem.setPersistent(false);
      golem.setRemoveWhenFarAway(false);
      golem.setCanPickupItems(false);
      golem.setAttributeBase(Attributes.MAX_HEALTH, health);
      golem.setAttributeBase(Attributes.ATTACK_DAMAGE, Math.max(0D, attack));
      golem.setHealth(health);
      raised.set(golem);
    });
    MobRef golem = raised.get();
    if (golem == null || !spawned.isValid()) {
      if (spawned.isValid()) {
        spawned.remove();
      }
      return null;
    }
    if (behaviour == GolemCoreType.GUARDIAN) {
      golem.goals().add(2, new GuardOwner(golem, owner));
    }
    Temporary live = new Temporary(owner.uuid(), System.currentTimeMillis() + lifeMillis);
    LIVE.put(golem.uuid(), live);
    watch(golem, owner);
    return golem;
  }

  /** True for a golem raised by {@link #spawn}, and for one saved with the mark. */
  public static boolean is(EntityRef entity) {
    return entity != null && (LIVE.containsKey(entity.uuid()) || entity.data().has(MARKER));
  }

  /** The player who raised {@code golem}, or null. */
  public static @Nullable UUID owner(EntityRef golem) {
    Temporary live = golem == null ? null : LIVE.get(golem.uuid());
    return live == null ? null : live.owner();
  }

  /** A temporary golem found marked in a loaded chunk is leftover from a crash and is removed. */
  public static boolean sweepLeftover(MobRef mob) {
    if (!mob.data().has(MARKER) || LIVE.containsKey(mob.uuid())) {
      return false;
    }
    mob.remove();
    return true;
  }

  /** Clears the drops and XP of a temporary golem that died. */
  public static void settleDeath(EntityDeathEvent e) {
    if (is(e.entity())) {
      e.drops().clear();
      e.setDroppedExp(0);
      LIVE.remove(e.entity().uuid());
    }
  }

  /** Removes every temporary golem still standing; called when Golemancy stops. */
  public static void clear() {
    for (UUID id : Set.copyOf(LIVE.keySet())) {
      Temporary live = LIVE.remove(id);
      EntityRef golem = live == null ? null : live.entity();
      if (golem != null) {
        AdaptApi.scheduler().runEntity(golem, golem::remove, 0L, () -> {
        });
      }
    }
  }

  private static void watch(MobRef golem, PlayerRef owner) {
    Temporary live = LIVE.get(golem.uuid());
    if (live == null) {
      return;
    }
    live.bind(golem);
    Runnable check = new Runnable() {
      @Override
      public void run() {
        if (!golem.isValid() || golem.isDead()) {
          LIVE.remove(golem.uuid());
          return;
        }
        PlayerRef current = AdaptApi.platform().host().player(owner.uuid());
        if (System.currentTimeMillis() >= live.until() || current == null || !current.isOnline() || current.isDead()
            || !current.location().sameWorld(golem.location())) {
          LIVE.remove(golem.uuid());
          golem.remove();
          return;
        }
        if (!AdaptApi.scheduler().runEntity(golem, this, CHECK_TICKS, () -> LIVE.remove(golem.uuid()))) {
          LIVE.remove(golem.uuid());
          golem.remove();
        }
      }
    };
    if (!AdaptApi.scheduler().runEntity(golem, check, CHECK_TICKS, () -> LIVE.remove(golem.uuid()))) {
      LIVE.remove(golem.uuid());
      golem.remove();
    }
  }

  private static final class Temporary {
    private final UUID owner;
    private final long until;
    private volatile EntityRef entity;

    private Temporary(UUID owner, long until) {
      this.owner = owner;
      this.until = until;
    }

    UUID owner() {
      return owner;
    }

    long until() {
      return until;
    }

    EntityRef entity() {
      return entity;
    }

    void bind(EntityRef entity) {
      this.entity = entity;
    }
  }

  /** Follows the owner when they are far and goes for whatever is hunting them. */
  private static final class GuardOwner implements AdaptGoal {
    private static final Id KEY = Id.adapt("golemancy/temporary_guard");

    private final MobRef golem;
    private final PlayerRef owner;

    private GuardOwner(MobRef golem, PlayerRef owner) {
      this.golem = golem;
      this.owner = owner;
    }

    @Override
    public Id key() {
      return KEY;
    }

    @Override
    public Set<GoalFlag> flags() {
      return Set.of(GoalFlag.MOVE);
    }

    @Override
    public boolean shouldActivate() {
      return golem.isValid() && owner.isOnline() && owner.location().sameWorld(golem.location())
          && owner.location().distanceSquared(golem.location()) > FOLLOW_FROM * FOLLOW_FROM;
    }

    @Override
    public boolean shouldStayActive() {
      return golem.isValid() && owner.isOnline() && owner.location().sameWorld(golem.location())
          && owner.location().distanceSquared(golem.location()) > FOLLOW_TO * FOLLOW_TO;
    }

    @Override
    public void tick() {
      LivingRef threat = golem.target();
      if (threat == null || !threat.isValid() || threat.isDead()) {
        golem.pathTo(owner.location(), FOLLOW_SPEED);
      }
    }

    @Override
    public void stop() {
      golem.stopPathing();
    }
  }
}
