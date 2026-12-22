package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sinks a mob into the ground without changing a block: its AI pauses, it takes no suffocation, nobody may place a
 * block into the two cells it came from, and it comes back to exactly where it stood on release, death, chunk unload
 * or Adapt stop. Its origin is kept on the entity too, so a crash leaves nothing buried: the mob is dug out when its
 * chunk's entities next load.
 */
public final class Burial {
  private static final Map<UUID, Buried> BURIED = new ConcurrentHashMap<>();
  private static final DataKey<String> ORIGIN = DataKey.adapt("burial_origin", DataCodecs.STRING);

  private Burial() {
  }

  /**
   * Sinks {@code target} {@code depth} blocks for {@code holdTicks}; {@code onRelease} runs once when it comes back,
   * however that happens. False for players, bosses, claimed creatures, a mob {@code owner} may not move, one already
   * buried, or one without two open cells where it stands.
   */
  public static boolean bury(LivingRef target, double depth, int holdTicks, PlayerRef owner, Runnable onRelease) {
    if (depth <= 0D || holdTicks < 1 || target instanceof PlayerRef || TargetRules.isBoss(target)
        || TargetRules.claimed(target) || !TargetRules.movable(owner, target) || BURIED.containsKey(target.uuid())) {
      return false;
    }
    Loc origin = target.location();
    WorldRef world = origin.world();
    BlockRef feet = world.blockAt(origin.blockX(), origin.blockY(), origin.blockZ());
    BlockRef head = feet.relative(0, 1, 0);
    if (!feet.isPassable() || !head.isPassable()) {
      return false;
    }
    boolean aware = !(target instanceof MobRef mob) || mob.isAware();
    Buried buried = new Buried(target, origin, feet, head, aware, target.hasGravity(), onRelease);
    BURIED.put(target.uuid(), buried);
    target.data().set(ORIGIN, encode(origin, aware));
    if (target instanceof MobRef mob) {
      mob.setAware(false);
    }
    target.setGravity(false);
    target.setVelocity(Vec3.ZERO);
    target.teleport(new Loc(world, origin.x(), origin.y() - depth, origin.z(), origin.yaw(), origin.pitch()),
        TeleportCause.PLUGIN);
    Runnable expire = () -> {
      if (BURIED.get(target.uuid()) == buried) {
        release(target.uuid());
      }
    };
    if (!AdaptApi.scheduler().runEntity(target, expire, holdTicks, expire)) {
      release(target.uuid());
      return false;
    }
    return true;
  }

  /** Whether the entity is buried now. */
  public static boolean buried(EntityRef entity) {
    return BURIED.containsKey(entity.uuid());
  }

  /** Brings the entity back now; false when it was not buried. */
  public static boolean release(UUID entity) {
    Buried buried = BURIED.remove(entity);
    if (buried == null) {
      return false;
    }
    LivingRef target = buried.target;
    target.data().remove(ORIGIN);
    if (target.isValid()) {
      target.teleport(buried.origin, TeleportCause.PLUGIN);
      target.setGravity(buried.gravity);
      if (target instanceof MobRef mob) {
        mob.setAware(buried.aware);
      }
    }
    try {
      buried.onRelease.run();
    } catch (RuntimeException failure) {
      AdaptApi.log().warn("A burial release callback failed: " + failure.getMessage());
    }
    return true;
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new PairStateCleanup((UUID ignored) -> {
    }, () -> {
      for (UUID entity : List.copyOf(BURIED.keySet())) {
        release(entity);
      }
    }));
    registrar.listener(new Guard());
  }

  private static String encode(Loc origin, boolean aware) {
    return origin.x() + "," + origin.y() + "," + origin.z() + "," + origin.yaw() + "," + origin.pitch() + "," + aware;
  }

  /** A mob left buried by a crash: back to its origin, awake again. */
  private static void recover(EntityRef entity) {
    String stored = entity.data().get(ORIGIN);
    if (stored == null || BURIED.containsKey(entity.uuid())) {
      return;
    }
    entity.data().remove(ORIGIN);
    String[] parts = stored.split(",");
    if (parts.length != 6) {
      return;
    }
    try {
      Loc origin = new Loc(entity.world(), Double.parseDouble(parts[0]), Double.parseDouble(parts[1]),
          Double.parseDouble(parts[2]), Float.parseFloat(parts[3]), Float.parseFloat(parts[4]));
      entity.teleport(origin, TeleportCause.PLUGIN);
    } catch (NumberFormatException unreadable) {
      AdaptApi.log().verbose("Burial skipped an unreadable origin " + stored);
    }
    entity.setGravity(true);
    if (entity instanceof MobRef mob) {
      mob.setAware(Boolean.parseBoolean(parts[5]));
    }
  }

  private static @Nullable Buried at(BlockRef block) {
    for (Buried buried : BURIED.values()) {
      if (buried.feet.equals(block) || buried.head.equals(block)) {
        return buried;
      }
    }
    return null;
  }

  /** Suffocation, block placement into the reserved cells, lethal hits, deaths and unloads of buried mobs. */
  public static final class Guard {
    @Handle(priority = EventPriority.LOWEST)
    public void on(EntityDamageEvent e) {
      if (e.cause() == DamageCause.SUFFOCATION && BURIED.containsKey(e.entity().uuid())) {
        e.setCancelled(true);
      }
    }

    /** A lethal hit brings the mob up first, so it dies and drops where it stood. */
    @Handle(priority = EventPriority.MONITOR)
    public void lethal(EntityDamageEvent e) {
      if (e.entity() instanceof LivingRef living && BURIED.containsKey(living.uuid())
          && e.finalDamage() >= living.health()) {
        release(living.uuid());
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityDeathEvent e) {
      release(e.entity().uuid());
    }

    @Handle(priority = EventPriority.LOW)
    public void on(BlockPlaceEvent e) {
      if (!BURIED.isEmpty() && at(e.block()) != null) {
        e.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(ChunkEvent e) {
      if (e.phase() != ChunkEvent.Phase.UNLOAD || BURIED.isEmpty()) {
        return;
      }
      for (Buried buried : List.copyOf(BURIED.values())) {
        Loc origin = buried.origin;
        if (origin.world().uid().equals(e.world().uid()) && (origin.blockX() >> 4) == e.chunk().x()
            && (origin.blockZ() >> 4) == e.chunk().z()) {
          release(buried.target.uuid());
        }
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(ChunkEntitiesEvent e) {
      if (e.phase() != ChunkEntitiesEvent.Phase.LOAD) {
        for (EntityRef entity : e.entities()) {
          release(entity.uuid());
        }
        return;
      }
      for (EntityRef entity : e.entities()) {
        recover(entity);
      }
    }
  }

  private static final class Buried {
    private final LivingRef target;
    private final Loc origin;
    private final BlockRef feet;
    private final BlockRef head;
    private final boolean aware;
    private final boolean gravity;
    private final Runnable onRelease;

    private Buried(LivingRef target, Loc origin, BlockRef feet, BlockRef head, boolean aware, boolean gravity,
                   Runnable onRelease) {
      this.target = target;
      this.origin = origin;
      this.feet = feet;
      this.head = head;
      this.aware = aware;
      this.gravity = gravity;
      this.onRelease = onRelease;
    }
  }
}
