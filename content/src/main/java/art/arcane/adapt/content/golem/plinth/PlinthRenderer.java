package art.arcane.adapt.content.golem.plinth;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * The item displays over a plinth's blocks. Placed items grow in and taken items ease out. A ritual's items spiral into
 * the core on one {@link RigTimeline}, the result grows out of it once the last has arrived, and a ritual that stops
 * short sends them home along the way they came. The displays only show what the slots hold; nothing here stores items.
 */
final class PlinthRenderer {
  static final int IDLE_STEP_TICKS = 20;
  private static final double CENTER = 0.5D;
  private static final int SNAP_GAP_TICKS = 2;
  private static final int GATHER_SPARE_TICKS = 40;
  private static final int HOVER_TICKS = 60;
  private static final int RETURN_CAP_TICKS = 60;
  private static final int FALLBACK_TICKS = 6;
  private static final double TICK_MILLIS = 50D;

  private final PlinthPlatform platform;
  private final Map<PlinthSpot, Rendered> rendered = new ConcurrentHashMap<>();
  private final Map<PlinthSpot, Show> shows = new ConcurrentHashMap<>();
  private final AtomicLong tokens = new AtomicLong();

  PlinthRenderer(PlinthPlatform platform) {
    this.platform = Objects.requireNonNull(platform);
  }

  static Loc itemAt(WorldRef world, PlinthSpot spot) {
    return new Loc(world, spot.x() + CENTER, spot.y() + CENTER + InfusionVortex.ITEM_HEIGHT, spot.z() + CENTER);
  }

  /** Shows {@code item} over {@code spot}, growing it in when {@code grow}. */
  void spawn(WorldRef world, PlinthSpot spot, ItemRef item, boolean grow) {
    despawn(spot);
    Loc at = itemAt(world, spot);
    ItemDisplayRef display = platform.spawnDisplay(at, item);
    Rendered entry = new Rendered(world, spot, display);
    rendered.put(spot, entry);
    pose(display, PlinthMotion.rest(0D, grow ? 0D : 1D), 0);
    if (!grow) {
      idle(entry, 0D);
      return;
    }
    DisplayRig rig = platform.rig(at, PlinthMotion.GROW_TICKS + RigTimeline.STEP + SNAP_GAP_TICKS + 2);
    if (rig == null) {
      platform.runEntity(display, () -> {
        if (rendered.get(spot) == entry && entry.show == null) {
          pose(display, PlinthMotion.rest(PlinthMotion.IDLE_RADIANS_PER_TICK * SNAP_GAP_TICKS, 1D), PlinthMotion.GROW_TICKS);
        }
      }, SNAP_GAP_TICKS);
      idle(entry, 0D);
      return;
    }
    RigTimeline growing = RigTimeline.on(rig).motion(display, (int tick) -> PlinthMotion.grow(0D, tick)).length(PlinthMotion.GROW_TICKS);
    growing.onFinish(() -> {
      if (rendered.get(spot) == entry && entry.motion == growing) {
        entry.motion = null;
        idle(entry, PlinthMotion.IDLE_RADIANS_PER_TICK * PlinthMotion.GROW_TICKS);
      }
    });
    entry.motion = growing;
    growing.start();
  }

  /** Eases the item over {@code spot} out and removes it. */
  void leave(PlinthSpot spot) {
    Rendered entry = rendered.remove(spot);
    if (entry == null) {
      return;
    }
    ItemDisplayRef display = entry.display;
    Show show = entry.show;
    Transform from = current(entry);
    halt(entry);
    platform.runEntity(display, () -> remove(display), PlinthMotion.LEAVE_TICKS + RigTimeline.STEP + 1);
    if (show != null && show.leave(entry, from)) {
      return;
    }
    DisplayRig rig = platform.rig(itemAt(entry.world, spot), PlinthMotion.LEAVE_TICKS + RigTimeline.STEP + 2);
    if (rig == null) {
      pose(display, PlinthMotion.leave(from, PlinthMotion.LEAVE_TICKS), PlinthMotion.LEAVE_TICKS);
      return;
    }
    RigTimeline.on(rig).motion(display, (int tick) -> PlinthMotion.leave(from, tick)).length(PlinthMotion.LEAVE_TICKS).start();
  }

  /** Removes the item over {@code spot} at once, as its chunk goes. */
  void despawn(PlinthSpot spot) {
    Rendered entry = rendered.remove(spot);
    if (entry != null) {
      halt(entry);
      remove(entry.display);
    }
  }

  /** Whether a display stands over {@code spot}. */
  boolean holds(PlinthSpot spot) {
    return rendered.containsKey(spot);
  }

  /** Starts {@code ritual}'s items toward the core. */
  void gather(WorldRef world, InfusionRitual ritual) {
    PlinthSpot center = ritual.center();
    Show previous = shows.remove(center);
    if (previous != null) {
      previous.stop();
      settle(previous, true);
    }
    int duration = ritual.infusion().durationTicks();
    int lifetime = duration + GATHER_SPARE_TICKS + PlinthMotion.BLOOM_TICKS + HOVER_TICKS + RETURN_CAP_TICKS;
    Show show = new Show(center, platform.rig(itemAt(world, center), lifetime), duration);
    for (PlinthSlot slot : PlinthSlot.values()) {
      Rendered entry = rendered.get(center.slot(slot));
      if (entry != null) {
        show.members.put(entry, slot);
      }
    }
    if (show.members.isEmpty()) {
      show.stop();
      return;
    }
    shows.put(center, show);
    if (show.rig == null) {
      return;
    }
    Map<DisplayRef, RigTimeline.Pose> poses = new LinkedHashMap<>();
    for (Map.Entry<Rendered, PlinthSlot> member : show.members.entrySet()) {
      Rendered entry = member.getKey();
      PlinthSlot slot = member.getValue();
      double spin = PlinthMotion.spinOf(current(entry).leftRotation());
      halt(entry);
      entry.show = show;
      poses.put(entry.display, (int tick) -> {
        double share = PlinthMotion.share(slot, tick, duration);
        return PlinthMotion.pose(slot, share, duration, PlinthMotion.spin(spin, tick, share));
      });
    }
    show.play(poses, duration + GATHER_SPARE_TICKS, () -> strand(show));
  }

  /**
   * The ingredients at {@code center} are spent: their seeds fade into the core as {@code result} grows out of it. The
   * seeds stay until {@link #delivered} or {@link #home}, so nothing is gone before the result shows.
   */
  void bloom(PlinthSpot center, Supplier<ItemRef> result) {
    Show show = shows.get(center);
    if (show == null) {
      return;
    }
    if (!show.live()) {
      return;
    }
    show.bloomed = true;
    Map<DisplayRef, RigTimeline.Pose> poses = new LinkedHashMap<>();
    for (Rendered entry : show.members.keySet()) {
      Transform seed = current(entry);
      poses.put(entry.display, (int tick) -> PlinthMotion.fading(seed, tick));
    }
    show.result = show.rig.item(result.get(), PlinthMotion.result(0), Billboard.FIXED, null);
    if (show.result != null) {
      poses.put(show.result, PlinthMotion::result);
    }
    show.base = 0;
    show.play(poses, PlinthMotion.BLOOM_TICKS + HOVER_TICKS, () -> {
    });
  }

  /** The result at {@code center} is out in the world: its stand-in and the spent seeds go in the same tick. */
  void delivered(PlinthSpot center) {
    Show show = shows.remove(center);
    if (show == null) {
      return;
    }
    show.stop();
    for (Map.Entry<Rendered, PlinthSlot> member : show.members.entrySet()) {
      Rendered entry = member.getKey();
      if (rendered.remove(center.slot(member.getValue()), entry)) {
        halt(entry);
        remove(entry.display);
      }
    }
  }

  /** {@code ritual} stopped short: its items unwind home and the result, if it had shown, sinks back into the core. */
  void home(InfusionRitual ritual) {
    PlinthSpot center = ritual.center();
    Show show = shows.get(center);
    if (show == null) {
      return;
    }
    if (!show.live()) {
      settle(show, true);
      return;
    }
    int duration = show.duration;
    int tick = show.base + show.timeline.tick();
    int regrow = show.bloomed ? PlinthMotion.REGROW_TICKS : 0;
    int length = regrow;
    Map<DisplayRef, RigTimeline.Pose> poses = new LinkedHashMap<>();
    for (Map.Entry<Rendered, PlinthSlot> member : show.members.entrySet()) {
      Rendered entry = member.getKey();
      PlinthSlot slot = member.getValue();
      if (rendered.get(center.slot(slot)) != entry) {
        continue;
      }
      double from = show.bloomed ? 1D : PlinthMotion.share(slot, tick, duration);
      double spin = PlinthMotion.spinOf(current(entry).leftRotation());
      int unwind = PlinthMotion.returnTicks(slot, from, duration);
      length = Math.max(length, regrow + unwind);
      poses.put(entry.display, (int at) -> PlinthMotion.homeward(slot, from, duration, spin, at, regrow, unwind));
    }
    if (show.result != null) {
      Transform shown = show.current(show.result);
      poses.put(show.result, (int at) -> PlinthMotion.withdrawn(shown, at));
    }
    show.bloomed = false;
    show.base = 0;
    show.play(poses, length, () -> settle(show, false));
  }

  void shutdown() {
    // Folia disables plugins on its shutdown thread after the regions stop, where removing an entity
    // throws. The displays are non-persistent, so the chunk save that follows drops them anyway.
    if (platform.regionsHalted()) {
      shows.clear();
      rendered.clear();
      return;
    }
    for (Show show : List.copyOf(shows.values())) {
      show.stop();
    }
    shows.clear();
    for (PlinthSpot spot : List.copyOf(rendered.keySet())) {
      despawn(spot);
    }
  }

  private void strand(Show show) {
    if (shows.get(show.center) == show) {
      settle(show, true);
    }
  }

  private void settle(Show show, boolean ease) {
    shows.remove(show.center, show);
    for (Map.Entry<Rendered, PlinthSlot> member : show.members.entrySet()) {
      Rendered entry = member.getKey();
      if (rendered.get(show.center.slot(member.getValue())) != entry || (entry.show != show && entry.show != null)) {
        continue;
      }
      boolean held = entry.show == show;
      entry.show = null;
      double spin = PlinthMotion.spinOf(entry.display.transform() == null ? Transform.IDENTITY.leftRotation()
          : entry.display.transform().leftRotation());
      if (ease && held) {
        pose(entry.display, PlinthMotion.rest(spin, 1D), FALLBACK_TICKS);
      }
      if (held) {
        idle(entry, spin);
      }
    }
  }

  private Transform current(Rendered entry) {
    Show show = entry.show;
    if (show != null && show.live()) {
      return show.current(entry.display);
    }
    double ticks = Math.max(0D, Math.min(IDLE_STEP_TICKS, (platform.nowMillis() - entry.idleSince) / TICK_MILLIS));
    return PlinthMotion.rest(entry.idleFrom + (PlinthMotion.IDLE_RADIANS_PER_TICK * ticks), 1D);
  }

  private void idle(Rendered entry, double spin) {
    long token = tokens.incrementAndGet();
    entry.token = token;
    entry.idleFrom = spin;
    entry.idleTo = spin;
    entry.idleSince = platform.nowMillis();
    platform.runEntity(entry.display, () -> step(entry, token), IDLE_STEP_TICKS);
  }

  private void step(Rendered entry, long token) {
    if (rendered.get(entry.spot) != entry || entry.token != token || !entry.display.isValid()) {
      return;
    }
    entry.idleFrom = entry.idleTo;
    entry.idleTo = entry.idleFrom + (PlinthMotion.IDLE_RADIANS_PER_TICK * IDLE_STEP_TICKS);
    entry.idleSince = platform.nowMillis();
    pose(entry.display, PlinthMotion.rest(entry.idleTo, 1D), IDLE_STEP_TICKS);
    platform.runEntity(entry.display, () -> step(entry, token), IDLE_STEP_TICKS);
  }

  private static void halt(Rendered entry) {
    entry.token = 0L;
    RigTimeline motion = entry.motion;
    entry.motion = null;
    if (motion != null) {
      motion.cancel();
    }
  }

  private static void pose(DisplayRef display, Transform pose, int ticks) {
    display.setInterpolationDelay(0);
    display.setInterpolationDuration(ticks);
    display.setTransform(pose);
  }

  private void remove(ItemDisplayRef display) {
    if (!display.isValid()) {
      return;
    }
    if (platform.owns(display)) {
      display.remove();
      return;
    }
    platform.runEntity(display, () -> {
      if (display.isValid()) {
        display.remove();
      }
    }, 0);
  }

  private static final class Rendered {
    private final WorldRef world;
    private final PlinthSpot spot;
    private final ItemDisplayRef display;
    private volatile long token;
    private volatile @Nullable RigTimeline motion;
    private volatile @Nullable Show show;
    private double idleFrom;
    private double idleTo;
    private long idleSince;

    private Rendered(WorldRef world, PlinthSpot spot, ItemDisplayRef display) {
      this.world = world;
      this.spot = spot;
      this.display = Objects.requireNonNull(display);
    }
  }

  /** One ritual's choreography: the members it moves and the timeline moving them, on one rig. */
  private static final class Show {
    private final PlinthSpot center;
    private final @Nullable DisplayRig rig;
    private final int duration;
    private final Map<Rendered, PlinthSlot> members = new LinkedHashMap<>();
    private @Nullable RigTimeline timeline;
    private Map<DisplayRef, RigTimeline.Pose> poses = Map.of();
    private int length;
    private int base;
    private Runnable finish = () -> {
    };
    private @Nullable ItemDisplayRef result;
    private boolean bloomed;

    private Show(PlinthSpot center, @Nullable DisplayRig rig, int duration) {
      this.center = center;
      this.rig = rig;
      this.duration = duration;
    }

    private boolean live() {
      return rig != null && !rig.closed() && timeline != null;
    }

    private Transform current(DisplayRef display) {
      RigTimeline.Pose pose = poses.get(display);
      return pose == null || timeline == null ? display.transform() : pose.at(timeline.tick());
    }

    private void play(Map<DisplayRef, RigTimeline.Pose> next, int ticks, Runnable then) {
      if (rig == null || rig.closed()) {
        return;
      }
      RigTimeline played = RigTimeline.on(rig);
      for (Map.Entry<DisplayRef, RigTimeline.Pose> part : next.entrySet()) {
        played.motion(part.getKey(), part.getValue());
      }
      played.length(ticks).onFinish(then);
      RigTimeline previous = timeline;
      poses = next;
      length = ticks;
      finish = then;
      timeline = played;
      if (previous == null) {
        played.start();
      } else {
        previous.cancelInto(played);
      }
    }

    /** Eases {@code entry} out from {@code from} while the others carry on; false when nothing is playing. */
    private boolean leave(Rendered entry, Transform from) {
      members.remove(entry);
      if (!live() || bloomed) {
        return false;
      }
      int at = timeline.tick();
      Map<DisplayRef, RigTimeline.Pose> next = new LinkedHashMap<>();
      for (Map.Entry<DisplayRef, RigTimeline.Pose> part : poses.entrySet()) {
        RigTimeline.Pose pose = part.getValue();
        next.put(part.getKey(), part.getKey() == entry.display ? (int tick) -> PlinthMotion.leave(from, tick)
            : (int tick) -> pose.at(tick + at));
      }
      next.putIfAbsent(entry.display, (int tick) -> PlinthMotion.leave(from, tick));
      base += at;
      play(next, Math.max(PlinthMotion.LEAVE_TICKS, length - at), finish);
      return true;
    }

    private void stop() {
      RigTimeline playing = timeline;
      if (playing != null) {
        playing.cancel();
      } else if (rig != null) {
        rig.close();
      }
    }
  }
}
