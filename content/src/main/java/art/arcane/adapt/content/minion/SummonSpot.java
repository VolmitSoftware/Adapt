package art.arcane.adapt.content.minion;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;

/**
 * Where a summon stands when it is raised on its owner: beside or behind them with room to stand, never inside them,
 * so its body never fills the owner's first-person view.
 */
public final class SummonSpot {
  /** Horizontal distance under which a spawn point counts as on top of the owner. */
  static final double CROWDED = 1.0D;
  /** How far from the owner's feet the summon stands. */
  static final double REACH = 1.6D;

  private SummonSpot() {
  }

  /**
   * {@code at}, unless it sits on top of {@code owner}: then the first spot behind, behind to a side, or to a side of
   * the owner with two free blocks over solid ground, facing the way the owner faces. {@code at} when none has room.
   */
  public static Loc beside(EntityRef owner, Loc at) {
    Loc self = owner.location();
    if (!crowds(self, at)) {
      return at;
    }
    WorldRef world = self.world();
    for (Vec3 offset : offsets(self.yaw())) {
      for (int rise = 0; rise >= -1; rise--) {
        Loc spot = new Loc(world, self.x() + offset.x(), self.y() + rise, self.z() + offset.z(), self.yaw(), 0.0F);
        if (standable(world, spot)) {
          return spot;
        }
      }
    }
    return at;
  }

  /**
   * A spot at the owner's side with two free blocks over solid ground, then behind to a side, then behind; the owner's
   * feet when none has room. Off the line a third-person camera looks along, so the summon never hides the owner.
   */
  public static Loc flank(EntityRef owner) {
    Loc self = owner.location();
    WorldRef world = self.world();
    for (Vec3 offset : flankOffsets(self.yaw())) {
      for (int rise = 0; rise >= -1; rise--) {
        Loc spot = new Loc(world, self.x() + offset.x(), self.y() + rise, self.z() + offset.z(), self.yaw(), 0.0F);
        if (standable(world, spot)) {
          return spot;
        }
      }
    }
    return self;
  }

  /** Offsets from the owner's feet for {@link #flank}: the sides first, then behind to a side, then straight behind. */
  static List<Vec3> flankOffsets(float yaw) {
    List<Vec3> behindFirst = offsets(yaw);
    return List.of(behindFirst.get(3), behindFirst.get(4), behindFirst.get(1), behindFirst.get(2), behindFirst.get(0));
  }

  /** Whether {@code at} is in the owner's world and within {@link #CROWDED} of their feet, at about their height. */
  static boolean crowds(Loc owner, Loc at) {
    if (owner == null || at == null || owner.world() == null || !owner.sameWorld(at)) {
      return false;
    }
    double dx = at.x() - owner.x();
    double dz = at.z() - owner.z();
    return (dx * dx) + (dz * dz) < CROWDED * CROWDED && Math.abs(at.y() - owner.y()) < 2.0D;
  }

  /** Offsets from the owner's feet in order of preference for an owner facing {@code yaw}: behind first, then the sides. */
  static List<Vec3> offsets(float yaw) {
    double radians = Math.toRadians(yaw);
    Vec3 forward = new Vec3(-Math.sin(radians), 0.0D, Math.cos(radians));
    Vec3 right = new Vec3(-forward.z(), 0.0D, forward.x());
    Vec3 back = forward.multiply(-1.0D);
    double diagonal = REACH / Math.sqrt(2.0D);
    return List.of(
        back.multiply(REACH),
        back.multiply(diagonal).add(right.multiply(diagonal)),
        back.multiply(diagonal).add(right.multiply(-diagonal)),
        right.multiply(REACH),
        right.multiply(-REACH),
        forward.multiply(diagonal).add(right.multiply(diagonal)),
        forward.multiply(diagonal).add(right.multiply(-diagonal)));
  }

  private static boolean standable(WorldRef world, Loc spot) {
    BlockRef feet = world.blockAt(spot);
    if (feet == null) {
      return false;
    }
    BlockRef head = feet.relative(0, 1, 0);
    BlockRef ground = feet.relative(0, -1, 0);
    return feet.isPassable() && head != null && head.isPassable() && ground != null && !ground.isPassable();
  }
}
