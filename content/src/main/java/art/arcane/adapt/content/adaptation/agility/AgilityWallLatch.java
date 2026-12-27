package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * Clinging to a wall mid-air: gravity is cancelled, the player is pulled against the wall and falls slowly. The
 * latched-wall map belongs to the owning adaptation.
 */
public final class AgilityWallLatch {
  public static final List<PlatformNeed> NEEDS = List.of(PlatformNeed.attribute(Attributes.GRAVITY));
  private static final String SLOT_LATCH = "latch";
  private static final double GRAVITY_CANCEL = -1D;
  private static final int[][] WALL_OFFSETS = {
      {0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0},
      {1, 0, -1}, {1, 0, 1}, {-1, 0, -1}, {-1, 0, 1},
      {1, 1, -1}, {1, 1, 1}, {-1, 1, -1}, {-1, 1, 1},
      {0, 1, -1}, {0, 1, 1}, {1, 1, 0}, {-1, 1, 0}
  };

  private static final double SURFACE_REACH = 1.2D;
  private static final List<LatchSurface> SURFACES = new CopyOnWriteArrayList<>();

  private final Adaptation<?> owner;
  private final Map<UUID, BlockRef> latchedWalls;
  private final Map<UUID, LatchSurface> surfaceHolds = new ConcurrentHashMap<>();

  public AgilityWallLatch(Adaptation<?> owner, Map<UUID, BlockRef> latchedWalls) {
    this.owner = owner;
    this.latchedWalls = latchedWalls;
  }

  /** Whether Skyrunner or Wall Jump holds the player on a wall; false where a movement kernel runs the latch. */
  public static boolean holds(PlayerRef p) {
    return (AdaptApi.content().adaptation(Skyrunner.ID).orElse(null) instanceof Skyrunner sky && sky.latch.latched(p.uuid()))
        || (AdaptApi.content().adaptation(AgilityWallJump.ID).orElse(null) instanceof AgilityWallJump jump
        && jump.latch.latched(p.uuid()));
  }

  public boolean latched(UUID id) {
    return latchedWalls.containsKey(id);
  }

  public boolean anyLatched() {
    return !latchedWalls.isEmpty();
  }

  public BlockRef wall(UUID id) {
    return latchedWalls.get(id);
  }

  /**
   * Adds a latch face that is not a block, such as a golem's side. The latch holds the block at the face's centre and
   * scales the release launch by {@link LatchSurface#releaseScale}.
   */
  public static void registerSurface(LatchSurface surface) {
    SURFACES.add(surface);
  }

  /** The first solid block beside or just above the player, else a registered surface's face, or null. */
  public BlockRef findWall(PlayerRef p) {
    return findWall(p, (BlockRef block) -> false);
  }

  /** As {@link #findWall(PlayerRef)}, also taking the blocks {@code alsoWall} accepts. */
  public BlockRef findWall(PlayerRef p, Predicate<BlockRef> alsoWall) {
    Loc location = p.location();
    BlockRef base = location.world().blockAt(location);
    for (int[] offset : WALL_OFFSETS) {
      BlockRef wall = base.relative(offset[0], offset[1], offset[2]);
      if (wall.isSolid() || alsoWall.test(wall)) {
        surfaceHolds.remove(p.uuid());
        return wall;
      }
    }
    for (LatchSurface surface : SURFACES) {
      Box face = surface.face(p, SURFACE_REACH);
      if (face != null) {
        surfaceHolds.put(p.uuid(), surface);
        return location.world().blockAt(new Loc(location.world(), (face.minX() + face.maxX()) / 2D,
            (face.minY() + face.maxY()) / 2D, (face.minZ() + face.maxZ()) / 2D));
      }
    }
    surfaceHolds.remove(p.uuid());
    return null;
  }

  /** The faces of every registered surface within {@code reach} of the player. */
  static List<Box> surfacesNear(PlayerRef p, double reach) {
    if (SURFACES.isEmpty()) {
      return List.of();
    }
    List<Box> faces = new ArrayList<>();
    for (LatchSurface surface : SURFACES) {
      Box face = surface.face(p, reach);
      if (face != null) {
        faces.add(face);
      }
    }
    return faces;
  }

  /** The launch scale of the surface the player holds; 1 on a block. */
  public double releaseScale(PlayerRef p) {
    LatchSurface surface = latchedWalls.containsKey(p.uuid()) ? surfaceHolds.get(p.uuid()) : null;
    return surface == null ? 1D : Math.max(0D, surface.releaseScale(p));
  }

  /** Holds the player on {@code wall} for this tick; true on first contact. */
  public boolean hold(PlayerRef p, BlockRef wall) {
    UUID id = p.uuid();
    boolean firstContact = !latchedWalls.containsKey(id);
    Vec3 velocity = p.velocity();
    Loc location = p.location();
    double shiftX = location.x() - (wall.x() + 0.5D);
    double shiftZ = location.z() - (wall.z() + 0.5D);
    p.setVelocity(new Vec3(velocity.x() - (shiftX / 16), velocity.y(), velocity.z() - (shiftZ / 16)));
    latchedWalls.put(id, wall);
    clearLatchedFallDistance(p);
    AdaptAttributeService.get().apply(p, owner.getId().toString(), SLOT_LATCH, Attributes.GRAVITY, GRAVITY_CANCEL, AttributeOperation.ADD_MULTIPLIED_TOTAL);
    Vec3 c = p.velocity();
    p.setVelocity(c.withY((c.y() * 0.35) - 0.0025));
    return firstContact;
  }

  /** Lets go of the wall; false when the player was not latched. */
  public boolean release(PlayerRef p) {
    if (latchedWalls.remove(p.uuid()) == null) {
      surfaceHolds.remove(p.uuid());
      return false;
    }
    surfaceHolds.remove(p.uuid());

    clearLatchedFallDistance(p);
    AdaptAttributeService.get().remove(p, owner.getId().toString(), SLOT_LATCH, Attributes.GRAVITY);
    return true;
  }

  /** The push-off effect when jumping away from {@code wall}. */
  public void kick(PlayerRef p, BlockRef wall, float pitch) {
    Loc feet = p.location();
    // Project the toe onto the nearest point of the actual face, including corner contacts.
    double x = Math.max(wall.x(), Math.min(wall.x() + 1D, feet.x()));
    double z = Math.max(wall.z(), Math.min(wall.z() + 1D, feet.z()));
    Vec3 away = new Vec3(feet.x() - x, 0D, feet.z() - z);
    Vec3 normal = away.lengthSquared() < 1.0E-6D ? Vec3.UP : away.normalize();
    Loc contact = feet.add(x - feet.x() + normal.x() * 0.04D, 0.22D, z - feet.z() + normal.z() * 0.04D);
    AgilityWallJump.kickFx(owner, p, contact, pitch);
  }

  static void clearLatchedFallDistance(PlayerRef p) {
    p.setFallDistance(0F);
  }

  /** A latch face beside the player that is not a block. */
  public interface LatchSurface {
    /** The face within {@code reach} blocks of the player, or null. */
    @Nullable Box face(PlayerRef player, double reach);

    double releaseScale(PlayerRef player);
  }
}
