package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A temporary ring of blocks around a point that pens the mobs inside: each is pulled back inside every few ticks
 * until the ring folds. Players are never held in, and cells near another player stay open.
 */
public final class PenRing {
  static final int CLAMP_TICKS = 5;
  private static final double INSET = 0.5D;
  private static final int SNAP_UP = 2;
  private static final int SNAP_DOWN = 4;
  private static final Set<String> FLIERS = Set.of("phantom", "ghast", "happy_ghast", "blaze", "bat", "vex", "allay",
      "bee", "parrot", "breeze", "wither", "ender_dragon");

  private final TemporaryTerrain.Lease lease;
  private final Loc center;
  private final double hold;
  private final Map<UUID, LivingRef> penned = new ConcurrentHashMap<>();
  private volatile @Nullable TaskHandle clamp;
  private int holdTicks;

  private PenRing(TemporaryTerrain.Lease lease, Loc center, double hold) {
    this.lease = lease;
    this.center = center;
    this.hold = hold;
  }

  /**
   * Raises a ring of {@code material}, {@code height} tall, at {@code radius} around {@code center}, each column
   * snapped to the ground, through {@link TemporaryTerrain#place} for {@code lifeTicks}. Cells within {@code playerGap}
   * of another player stay open. Null when no cell could be placed.
   */
  public static @Nullable PenRing raise(TemporaryTerrain terrain, PairAbility<?> owner, PlayerRef player, Loc center,
                                        double radius, int height, Id material, int lifeTicks, int playerGap) {
    return raise(terrain, owner, player, center, radius, height, material, lifeTicks, playerGap, lifeTicks);
  }

  /** Blocks can outlast the time the ring actively pulls escaping mobs back inside. */
  public static @Nullable PenRing raise(TemporaryTerrain terrain, PairAbility<?> owner, PlayerRef player, Loc center,
                                        double radius, int height, Id material, int lifeTicks, int playerGap, int holdTicks) {
    int ring = (int) Math.round(radius);
    if (ring < 1 || height < 1 || lifeTicks < 1) {
      return null;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(material);
    WorldRef world = center.world();
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>();
    for (int[] column : circle(ring)) {
      int x = center.blockX() + column[0];
      int z = center.blockZ() + column[1];
      int ground = ground(world, x, center.blockY(), z);
      if (ground == Integer.MIN_VALUE) {
        continue;
      }
      for (int y = ground; y < ground + height && y < world.maxHeight(); y++) {
        changes.add(new TemporaryTerrain.BlockChange(world.blockAt(x, y, z), state));
      }
    }
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, playerGap, true, true, null);
    TemporaryTerrain.Lease lease = terrain.place(player, changes, lifeTicks, rules);
    if (lease == null) {
      return null;
    }
    PenRing pen = new PenRing(lease, center, Math.max(0D, ring - INSET));
    pen.holdTicks = Math.min(holdTicks, lifeTicks);
    pen.pen(owner, player, ring);
    pen.clamp = AdaptApi.scheduler().repeatAt(center, pen::tick, CLAMP_TICKS, CLAMP_TICKS);
    return pen;
  }

  /** Folds the ring now and lets the mobs go. */
  public void close() {
    releaseMobs();
    lease.release();
  }

  private void releaseMobs() {
    TaskHandle task = clamp;
    clamp = null;
    if (task != null) {
      task.cancel();
    }
    penned.clear();
  }

  /** The ring's cells while it stands. */
  public TemporaryTerrain.Lease lease() {
    return lease;
  }

  private void pen(PairAbility<?> owner, PlayerRef player, int ring) {
    Box area = new Box(center.x() - ring, center.y() - SNAP_DOWN, center.z() - ring, center.x() + ring,
        center.y() + SNAP_UP + 2D, center.z() + ring);
    for (EntityRef entity : center.world().entitiesIn(area, (EntityRef found) -> found instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      if (pennable(living) && TargetRules.harmable(owner, player, living) && flat(living.location()) <= ring) {
        penned.put(living.uuid(), living);
      }
    }
  }

  private void tick() {
    if (!lease.live()) {
      close();
      return;
    }
    holdTicks -= CLAMP_TICKS;
    if (holdTicks <= 0) {
      releaseMobs();
      return;
    }
    for (LivingRef entity : List.copyOf(penned.values())) {
      if (!entity.isValid() || !entity.world().uid().equals(center.world().uid())) {
        penned.remove(entity.uuid());
        continue;
      }
      if (!AdaptApi.scheduler().owns(entity)) {
        continue;
      }
      Loc at = entity.location();
      double distance = flat(at);
      if (distance <= hold || distance == 0D) {
        continue;
      }
      double scale = hold / distance;
      Loc back = new Loc(at.world(), center.x() + ((at.x() - center.x()) * scale), at.y(),
          center.z() + ((at.z() - center.z()) * scale), at.yaw(), at.pitch());
      entity.teleport(back, TeleportCause.PLUGIN);
      entity.setVelocity(Vec3.ZERO);
      if (entity instanceof MobRef mob) {
        mob.setTarget(null);
      }
    }
  }

  private double flat(Loc at) {
    double dx = at.x() - center.x();
    double dz = at.z() - center.z();
    return Math.sqrt((dx * dx) + (dz * dz));
  }

  private static boolean pennable(LivingRef living) {
    return !(living instanceof PlayerRef) && !TargetRules.isBoss(living) && !TargetRules.claimed(living)
        && living.hasGravity() && !FLIERS.contains(living.type().path());
  }

  /** The first open cell standing on a solid block near {@code y}, from a little above down; MIN_VALUE when none. */
  private static int ground(WorldRef world, int x, int y, int z) {
    for (int at = y + SNAP_UP; at >= y - SNAP_DOWN; at--) {
      if (at - 1 < world.minHeight() || at >= world.maxHeight()) {
        continue;
      }
      BlockRef cell = world.blockAt(x, at, z);
      if ((cell.isAir() || cell.isReplaceable()) && !cell.isLiquid() && world.blockAt(x, at - 1, z).isSolid()) {
        return at;
      }
    }
    return Integer.MIN_VALUE;
  }

  /** Midpoint circle offsets of {@code radius} on the ground plane, each once. */
  static List<int[]> circle(int radius) {
    Set<Long> seen = new LinkedHashSet<>();
    List<int[]> points = new ArrayList<>();
    int x = radius;
    int z = 0;
    int decision = 1 - radius;
    while (x >= z) {
      int[][] octants = {{x, z}, {z, x}, {-z, x}, {-x, z}, {-x, -z}, {-z, -x}, {z, -x}, {x, -z}};
      for (int[] point : octants) {
        if (seen.add((((long) point[0]) << 32) ^ (point[1] & 0xFFFFFFFFL))) {
          points.add(point);
        }
      }
      z++;
      if (decision < 0) {
        decision += (2 * z) + 1;
      } else {
        x--;
        decision += (2 * (z - x)) + 1;
      }
    }
    return points;
  }
}
