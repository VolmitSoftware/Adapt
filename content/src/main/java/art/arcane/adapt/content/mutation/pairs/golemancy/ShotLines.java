package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Where a shot in flight passes the golems around it, for golems that react before it arrives. Runs on the shot's thread. */
final class ShotLines {
  private static final int MAX_TICKS = 40;
  private static final double MAX_REACH = 64D;
  private static final double MIN_SPEED = 0.2D;

  private ShotLines() {
  }

  /** The awake golems of online owners within {@code width} of the shot's straight path, soonest first. */
  static List<Crossing> ahead(ProjectileRef shot, double width) {
    Vec3 velocity = shot.velocity();
    double speed = velocity.length();
    if (speed < MIN_SPEED || !shot.isValid()) {
      return List.of();
    }
    double reach = Math.min(MAX_REACH, speed * MAX_TICKS);
    Vec3 from = shot.location().position();
    Vec3 unit = velocity.multiply(1D / speed);
    List<Crossing> found = new ArrayList<>();
    for (EntityRef near : shot.nearbyEntities(reach, reach, reach)) {
      Optional<GolemHandle> golem = Golems.of(near);
      if (golem.isEmpty()) {
        continue;
      }
      MobRef body = golem.get().entity();
      Vec3 center = body.location().position().add(0D, body.height() * 0.5D, 0D).subtract(from);
      double along = center.dot(unit);
      if (along <= 0D || along > reach) {
        continue;
      }
      Vec3 offset = center.subtract(unit.multiply(along));
      PlayerRef owner = Golems.owner(golem.get());
      if (owner != null && offset.length() <= width + body.width() * 0.5D) {
        found.add(new Crossing(golem.get(), owner, along, (int) Math.floor(along / speed), offset));
      }
    }
    found.sort(Comparator.comparingInt(Crossing::ticks));
    return found;
  }

  /** Whether {@code player} stands on the shot's path beyond {@code past} blocks along it, within {@code width}. */
  static boolean beyond(ProjectileRef shot, PlayerRef player, double past, double width) {
    Vec3 velocity = shot.velocity();
    double speed = velocity.length();
    if (speed < MIN_SPEED || !player.location().sameWorld(shot.location())) {
      return false;
    }
    Vec3 unit = velocity.multiply(1D / speed);
    Vec3 center = player.location().position().add(0D, player.height() * 0.5D, 0D).subtract(shot.location().position());
    double along = center.dot(unit);
    return along > past && along <= MAX_REACH && center.subtract(unit.multiply(along)).length() <= width;
  }

  /** A golem the shot reaches after {@code ticks}, {@code along} blocks out, its centre {@code offset} off the path. */
  record Crossing(GolemHandle golem, PlayerRef owner, double along, int ticks, Vec3 offset) {
  }
}
