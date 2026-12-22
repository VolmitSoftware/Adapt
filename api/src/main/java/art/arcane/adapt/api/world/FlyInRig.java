package art.arcane.adapt.api.world;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * The plain and pack tier of an item flight: the real item on a display rig along the same {@link FlyInPath} the
 * client mod draws. The caller picks the audience, {@link DisplayRig#fallbackViewer} when a {@link FlyInPort} flight
 * already reached the mod clients and every viewer when it did not, and still moves the real items. A spec made
 * {@link FlyInSpec#onlyFor} reaches that viewer alone within the audience, and a {@link FlyInSpec.FlightEnd#POINT}
 * flight to a spot shrinks into it, as on the mod clients.
 */
@ApiStatus.Experimental
public final class FlyInRig {
  private static final double REACH = 32.0D;
  private static final int CLOSE_TICKS = 2;
  private static final int MAX_ITEMS = 16;

  private FlyInRig() {
  }

  /** Flies {@code item} to {@code to}, whose landing point is taken now; false when no rig opened. */
  public static boolean fly(ContentComponent owner, ItemRef item, Loc from, EntityRef to, FlyInSpec spec,
                            @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    if (to == null || !to.isValid()) {
      return false;
    }
    return open(owner, item, from, landing(to, spec.end()), FlyInPath.shrinks(spec.end(), true), spec, cause, audience);
  }

  /** Flies {@code item} to the spot {@code to}; false when no rig opened. */
  public static boolean fly(ContentComponent owner, ItemRef item, Loc from, Loc to, FlyInSpec spec,
                            @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    return to != null && spec != null
        && open(owner, item, from, to.position(), FlyInPath.shrinks(spec.end(), false), spec, cause, audience);
  }

  /** Where a flight to {@code entity} lands for {@code end}. */
  static Vec3 landing(EntityRef entity, FlyInSpec.FlightEnd end) {
    Loc stands = entity.location();
    double eye = entity instanceof LivingRef living && living.eyeLocation() != null
        ? living.eyeLocation().y() - stands.y() : entity.height() * 0.85D;
    return FlyInPath.end(end, stands.position(), stands.yaw(), stands.yaw(), eye, entity.width(),
        entity instanceof PlayerRef player && player.leftHanded());
  }

  /** {@code audience} narrowed to the spec's one viewer, when it names one. */
  static Predicate<PlayerRef> audience(FlyInSpec spec, Predicate<PlayerRef> audience) {
    if (spec.viewer() == null) {
      return audience;
    }
    return (PlayerRef viewer) -> spec.viewer().equals(viewer.uuid()) && audience.test(viewer);
  }

  /**
   * The rig pose of the item that leaves {@code delay} ticks after the first, relative to {@code from}: it waits
   * there at no size, then flies.
   */
  static RigTimeline.Pose pose(Vec3 from, Vec3 to, FlyInSpec spec, boolean shrinks, int delay) {
    int travel = Math.max(1, spec.travelTicks());
    return (int tick) -> {
      int elapsed = tick - delay;
      if (elapsed <= 0) {
        Vec3 heading = FlyInPath.tangent(from, to, spec.arc(), 0.0D);
        return new Transform(Vec3.ZERO, FlyInPath.turn(spec.orientation(), heading, 0.0D, FlyInPath.SPIN_PER_TICK),
            elapsed == 0 ? size(FlyInPath.ITEM_SCALE) : Vec3.ZERO, Quat.IDENTITY);
      }
      double progress = Math.min(1.0D, elapsed / (double) travel);
      Vec3 at = FlyInPath.at(from, to, spec.arc(), progress).subtract(from);
      Vec3 tangent = FlyInPath.tangent(from, to, spec.arc(), progress);
      return new Transform(at, FlyInPath.turn(spec.orientation(), tangent, elapsed, FlyInPath.SPIN_PER_TICK),
          size(FlyInPath.scale(elapsed, travel, shrinks)), Quat.IDENTITY);
    };
  }

  private static boolean open(ContentComponent owner, ItemRef item, Loc from, Vec3 to, boolean shrinks, FlyInSpec spec,
                              @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    if (item == null || item.isEmpty() || from == null || spec == null || audience == null) {
      return false;
    }
    Predicate<PlayerRef> viewers = audience(spec, audience);
    int count = Math.max(1, Math.min(MAX_ITEMS, spec.count()));
    int travel = Math.max(1, spec.travelTicks());
    int length = travel + ((count - 1) * FlyInPath.STAGGER_TICKS);
    DisplayRig rig = DisplayRig.open(owner, from, REACH, length + CLOSE_TICKS, FxKind.AESTHETIC, cause, viewers);
    if (rig == null) {
      return false;
    }
    Vec3 start = from.position();
    RigTimeline timeline = RigTimeline.on(rig).length(length);
    for (int index = 0; index < count; index++) {
      int delay = index * FlyInPath.STAGGER_TICKS;
      RigTimeline.Pose pose = pose(start, to, spec, shrinks, delay);
      ItemDisplayRef part = rig.item(item, pose.at(0), Billboard.FIXED, null);
      timeline.motion(part, pose);
    }
    Id sound = spec.arriveSound();
    if (sound != null) {
      Loc landing = new Loc(from.world(), to.x(), to.y(), to.z(), 0.0F, 0.0F);
      timeline.at(length, () -> arrive(owner, landing, sound, cause, viewers));
    }
    timeline.start();
    return true;
  }

  private static void arrive(ContentComponent owner, Loc landing, Id sound, @Nullable PlayerRef cause,
                             Predicate<PlayerRef> audience) {
    WorldRef world = landing.world();
    if (world == null || !world.isLoaded()) {
      return;
    }
    double reachSquared = REACH * REACH;
    for (PlayerRef player : world.players()) {
      Loc stands = player.location();
      if (stands != null && stands.distanceSquared(landing) <= reachSquared && audience.test(player)) {
        Fx.now(owner, landing, FxPriority.TRANSITION, FxKind.AESTHETIC, cause).only(player).sound(sound, 1.0F, 1.0F);
      }
    }
  }

  private static Vec3 size(double scale) {
    return new Vec3(scale, scale, scale);
  }
}
