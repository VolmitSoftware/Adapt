package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.client.AdaptClientApi;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.entity.display.ItemDisplayMode;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/**
 * Display entities posed around one anchor for a short effect, for clients that cannot draw the effect's cue. The
 * parts are hidden by default and shown only to nearby players {@code audience} accepts, never saved with the chunk,
 * and removed on {@link #close}, at the rig's lifetime and when Adapt stops. Every part stands on the anchor and is
 * placed by its transform, so the rig lives on the anchor's region; call it from there.
 */
@ApiStatus.Experimental
public final class DisplayRig {
  private static final int MAX_LIVE = 96;
  private static final int MAX_PARTS = 48;
  /**
   * Ticks from a part's first showing before it may move. A client draws a part first where it finds it on its own next
   * tick, so a move sent sooner than that is never seen as one.
   */
  private static final int STAND_TICKS = 2;
  /**
   * Part views (one part shown to one player) all rigs share: every move of a part is sent once per view. An aesthetic
   * rig may take a twelfth of what is left; functional and small rigs count but are never cut.
   */
  private static final int PART_VIEWS = 12_000;
  private static final int RIG_SHARE = 12;
  /** Part views every rig may take however busy it is. */
  private static final int RIG_PART_VIEWS = 256;
  /** Rigs of up to this many parts are never cut: one may be all that shows of a creature that can be hit. */
  private static final int SMALL_RIG = 8;
  /** Players every rig may be shown to, so a small group loses nothing to a crowd elsewhere. */
  private static final int SMALL_GROUP = 16;
  private static final AtomicInteger SHOWN = new AtomicInteger();
  private static final Set<DisplayRig> LIVE = ConcurrentHashMap.newKeySet();

  private final ContentComponent owner;
  private final Loc anchor;
  private final double reach;
  private final FxKind kind;
  private final Predicate<PlayerRef> audience;
  private final @Nullable UUID cause;
  private final List<DisplayRef> parts = new CopyOnWriteArrayList<>();
  private final Set<UUID> viewers = ConcurrentHashMap.newKeySet();
  private final Map<DisplayRef, Move> held = new ConcurrentHashMap<>();
  private final Map<DisplayRef, Long> shownAt = new ConcurrentHashMap<>();
  private final Map<DisplayRef, Aim> aims = new ConcurrentHashMap<>();
  private final AtomicInteger partViews = new AtomicInteger();
  private volatile boolean closed;

  private DisplayRig(ContentComponent owner, Loc anchor, double reach, FxKind kind, Predicate<PlayerRef> audience,
                     @Nullable UUID cause) {
    this.owner = owner;
    this.cause = cause;
    this.anchor = anchor;
    this.reach = reach;
    this.kind = kind;
    this.audience = audience;
  }

  /**
   * A rig at {@code anchor} seen by players within {@code reach} blocks that {@code audience} accepts, closed after
   * {@code lifetimeTicks} at the latest; null when the effect is turned off or too many rigs are live. When the
   * server's effects mode draws particles instead of displays, it draws a short stand-in at {@code anchor} and
   * returns null.
   */
  public static @Nullable DisplayRig open(ContentComponent owner, Loc anchor, double reach, int lifetimeTicks,
                                          FxKind kind, @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    if (owner == null || anchor == null || anchor.world() == null || audience == null || !AdaptApi.isRunning()) {
      return null;
    }
    if (!Fx.displaysAllowed(kind)) {
      Fx.standIn(owner, anchor, kind, cause);
      return null;
    }
    if (LIVE.size() >= MAX_LIVE || !Fx.particlesAllowed(owner, kind, cause)) {
      return null;
    }
    DisplayRig rig = new DisplayRig(owner, anchor.withRotation(0F, 0F), Math.max(8D, reach), kind, audience,
        cause == null ? null : cause.uuid());
    LIVE.add(rig);
    if (!AdaptApi.scheduler().runAt(anchor, rig::close, Math.max(1, lifetimeTicks))) {
      LIVE.remove(rig);
      return null;
    }
    return rig;
  }

  /** Whether {@code viewer}'s client draws effect cues itself, so a cue's fallback rig must stay hidden from it. */
  public static boolean drawsCues(PlayerRef viewer) {
    return AdaptClientApi.renders(viewer, ClientFeature.FX_CUES);
  }

  /** A viewer a cue's fallback is for: one whose client does not draw cues. */
  public static boolean fallbackViewer(PlayerRef viewer) {
    return !drawsCues(viewer);
  }

  /** Whether a player {@code audience} accepts stands within {@code reach} blocks of {@code at}. */
  public static boolean anyViewer(@Nullable Loc at, double reach, Predicate<PlayerRef> audience) {
    WorldRef world = at == null ? null : at.world();
    if (world == null || !world.isLoaded()) {
      return false;
    }
    double reachSquared = reach * reach;
    for (PlayerRef player : world.players()) {
      Loc stands = player.location();
      if (stands != null && stands.distanceSquared(at) <= reachSquared && audience.test(player)) {
        return true;
      }
    }
    return false;
  }

  public Loc anchor() {
    return anchor;
  }

  public boolean closed() {
    return closed;
  }

  /** A block part at {@code pose}; null once closed, at the part cap, or for an unknown block. */
  public @Nullable BlockDisplayRef block(Id block, Transform pose, @Nullable Brightness light) {
    BlockStateRef state = block == null ? null : AdaptApi.platform().host().items().blockState(block);
    if (state == null || !room()) {
      return null;
    }
    BlockDisplayRef part;
    try {
      part = anchor.world().spawnBlockDisplay(anchor, state, (BlockDisplayRef display) -> {
        prepare(display, pose, light);
        display.setBlock(state);
      });
    } catch (Throwable error) {
      AdaptApi.log().error("DisplayRig failed to spawn a block part", error);
      return null;
    }
    return adopt(part, pose);
  }

  /** An item part at {@code pose}; null once closed, at the part cap, or for an empty item. */
  public @Nullable ItemDisplayRef item(ItemRef item, Transform pose, Billboard billboard, @Nullable Brightness light) {
    if (item == null || item.isEmpty() || !room()) {
      return null;
    }
    ItemRef shown = item.copyWithAmount(1);
    ItemDisplayRef part;
    try {
      part = anchor.world().spawnItemDisplay(anchor, shown, (ItemDisplayRef display) -> {
        prepare(display, pose, light);
        display.setItem(shown);
        display.setDisplayMode(ItemDisplayMode.FIXED);
        display.setBillboard(billboard == null ? Billboard.FIXED : billboard);
      });
    } catch (Throwable error) {
      AdaptApi.log().error("DisplayRig failed to spawn an item part", error);
      return null;
    }
    return adopt(part, pose);
  }

  /**
   * Moves {@code part} to {@code pose}, eased by the client over {@code ticks}. A move in the first ticks after the part
   * is shown starts a little later and arrives on time. A part that already stands there, or gets there no later, is
   * sent nothing.
   */
  public void pose(DisplayRef part, Transform pose, int ticks) {
    if (closed || part == null || !part.isValid()) {
      return;
    }
    long now = AdaptApi.clock().tick();
    long arrives = now + Math.max(0, ticks);
    Aim aim = aims.get(part);
    if (aim != null && aim.arrives() <= arrives && aim.pose().equals(pose)) {
      return;
    }
    aims.put(part, new Aim(pose, arrives));
    Long shown = shownAt.get(part);
    long wait = shown == null ? 0L : shown + STAND_TICKS - now;
    if (wait > 0L && ticks > wait) {
      Move move = new Move(pose, ticks - (int) wait);
      held.put(part, move);
      later((int) wait, () -> {
        if (held.remove(part, move)) {
          ease(part, pose, move.ticks());
        }
      });
      return;
    }
    held.remove(part);
    ease(part, pose, ticks);
  }

  private static void ease(DisplayRef part, Transform pose, int ticks) {
    if (!part.isValid()) {
      return;
    }
    part.setInterpolationDelay(0);
    part.setInterpolationDuration(Math.max(0, ticks));
    part.setTransform(pose);
  }

  /**
   * Shows every part to players in reach that the audience accepts and have not been shown it yet. In a crowd a
   * large aesthetic rig is shown to its causing player and the nearest others only. Add every part first: the limit
   * depends on how many the rig has.
   */
  public void reveal() {
    WorldRef world = anchor.world();
    if (closed || world == null || !world.isLoaded()) {
      return;
    }
    long now = AdaptApi.clock().tick();
    for (DisplayRef part : parts) {
      shownAt.putIfAbsent(part, now);
    }
    double reachSquared = reach * reach;
    List<PlayerRef> shown = new ArrayList<>();
    List<Watcher> found = new ArrayList<>();
    for (PlayerRef player : world.players()) {
      Loc at = player.location();
      double distance = at == null ? Double.POSITIVE_INFINITY : at.distanceSquared(anchor);
      if (distance > reachSquared || viewers.contains(player.uuid()) || !audience.test(player)) {
        continue;
      }
      if (player.uuid().equals(cause)) {
        shown.add(player);
      } else {
        found.add(new Watcher(player, distance));
      }
    }
    // A viewer who walked off still tracks the parts, so they keep their place until the rig closes.
    int places = Math.max(0, places() - viewers.size() - shown.size());
    if (found.size() > places) {
      found.sort(Comparator.comparingDouble(Watcher::distance));
    }
    found.stream().limit(places).map(Watcher::player).forEach(shown::add);
    charge(parts.size() * shown.size());
    for (PlayerRef player : shown) {
      viewers.add(player.uuid());
      AdaptApi.scheduler().runEntity(player, () -> {
        for (DisplayRef part : parts) {
          show(player, part);
        }
      });
    }
  }

  /** How many players may watch this rig: any number for a functional or small one. */
  private int places() {
    if (kind == FxKind.FUNCTIONAL || parts.size() <= SMALL_RIG) {
      return Integer.MAX_VALUE;
    }
    int left = PART_VIEWS - (SHOWN.get() - partViews.get());
    return Math.max(SMALL_GROUP, Math.max(RIG_PART_VIEWS, left / RIG_SHARE) / parts.size());
  }

  private void charge(int views) {
    partViews.addAndGet(views);
    SHOWN.addAndGet(views);
    if (closed) {
      discharge();
    }
  }

  private void discharge() {
    SHOWN.addAndGet(-partViews.getAndSet(0));
  }

  /** Runs {@code task} on the anchor's region after {@code delayTicks}, unless the rig has closed by then. */
  public void later(int delayTicks, Runnable task) {
    if (closed) {
      return;
    }
    AdaptApi.scheduler().runAt(anchor, () -> {
      if (!closed) {
        task.run();
      }
    }, Math.max(1, delayTicks));
  }

  /** Removes every part now. */
  public void close() {
    if (closed) {
      return;
    }
    closed = true;
    LIVE.remove(this);
    discharge();
    AdaptScheduler scheduler = AdaptApi.scheduler();
    boolean halted = scheduler.isRegionized() && !scheduler.isTickThread();
    for (DisplayRef part : parts) {
      if (!part.isValid()) {
        continue;
      }
      // Off the region threads at shutdown removal throws; the parts are never saved, so the chunk drops them.
      if (halted) {
        continue;
      }
      if (scheduler.owns(part)) {
        part.remove();
      } else {
        scheduler.runEntity(part, () -> {
          if (part.isValid()) {
            part.remove();
          }
        });
      }
    }
    parts.clear();
    held.clear();
    shownAt.clear();
    aims.clear();
    viewers.clear();
  }

  /** Closes every live rig {@code owner} opened. */
  public static void closeAll(ContentComponent owner) {
    for (DisplayRig rig : List.copyOf(LIVE)) {
      if (rig.owner == owner) {
        rig.close();
      }
    }
  }

  /** Closes every live rig {@code owner} opened for the player {@code cause}. */
  public static void closeAll(ContentComponent owner, UUID cause) {
    for (DisplayRig rig : List.copyOf(LIVE)) {
      if (rig.owner == owner && cause.equals(rig.cause)) {
        rig.close();
      }
    }
  }

  /** Closes every live rig. */
  public static void closeAll() {
    for (DisplayRig rig : List.copyOf(LIVE)) {
      rig.close();
    }
  }

  /** Live rigs, for tests and diagnostics. */
  public static int live() {
    return LIVE.size();
  }

  /**
   * The transform that sets a block model's point {@code pivot} (in its own 0 to 1 cube) at {@code at}, turned by
   * {@code rotation} and sized by {@code scale}.
   */
  public static Transform pinned(Vec3 at, Quat rotation, Vec3 scale, Vec3 pivot) {
    Vec3 offset = rotate(rotation, new Vec3(scale.x() * pivot.x(), scale.y() * pivot.y(), scale.z() * pivot.z()));
    return new Transform(at.subtract(offset), rotation, scale, Quat.IDENTITY);
  }

  /** The rotation that applies {@code b} first and {@code a} after. */
  public static Quat multiply(Quat a, Quat b) {
    return new Quat(
        (a.w() * b.x()) + (a.x() * b.w()) + (a.y() * b.z()) - (a.z() * b.y()),
        (a.w() * b.y()) - (a.x() * b.z()) + (a.y() * b.w()) + (a.z() * b.x()),
        (a.w() * b.z()) + (a.x() * b.y()) - (a.y() * b.x()) + (a.z() * b.w()),
        (a.w() * b.w()) - (a.x() * b.x()) - (a.y() * b.y()) - (a.z() * b.z()));
  }

  public static Vec3 rotate(Quat q, Vec3 v) {
    Vec3 axis = new Vec3(q.x(), q.y(), q.z());
    Vec3 t = axis.cross(v).multiply(2D);
    return v.add(t.multiply(q.w())).add(axis.cross(t));
  }

  /** The rotation taking the x, y and z axes onto the orthonormal {@code x}, {@code y} and {@code z}. */
  public static Quat basis(Vec3 x, Vec3 y, Vec3 z) {
    double trace = x.x() + y.y() + z.z();
    double qx;
    double qy;
    double qz;
    double qw;
    if (trace > 0D) {
      double s = Math.sqrt(trace + 1D) * 2D;
      qw = 0.25D * s;
      qx = (y.z() - z.y()) / s;
      qy = (z.x() - x.z()) / s;
      qz = (x.y() - y.x()) / s;
    } else if (x.x() > y.y() && x.x() > z.z()) {
      double s = Math.sqrt(1D + x.x() - y.y() - z.z()) * 2D;
      qw = (y.z() - z.y()) / s;
      qx = 0.25D * s;
      qy = (y.x() + x.y()) / s;
      qz = (z.x() + x.z()) / s;
    } else if (y.y() > z.z()) {
      double s = Math.sqrt(1D + y.y() - x.x() - z.z()) * 2D;
      qw = (z.x() - x.z()) / s;
      qx = (y.x() + x.y()) / s;
      qy = 0.25D * s;
      qz = (z.y() + y.z()) / s;
    } else {
      double s = Math.sqrt(1D + z.z() - x.x() - y.y()) * 2D;
      qw = (x.y() - y.x()) / s;
      qx = (z.x() + x.z()) / s;
      qy = (z.y() + y.z()) / s;
      qz = 0.25D * s;
    }
    return new Quat((float) qx, (float) qy, (float) qz, (float) qw);
  }

  /** A move that waits until every client has drawn its part once. */
  private record Move(Transform pose, int ticks) {
  }

  /** Where a part was last sent, and the tick it gets there. */
  private record Aim(Transform pose, long arrives) {
  }

  /** A player who may be shown the rig, by squared distance. */
  private record Watcher(PlayerRef player, double distance) {
  }

  private boolean room() {
    return !closed && parts.size() < MAX_PARTS && anchor.world() != null && anchor.world().isLoaded();
  }

  private void prepare(DisplayRef display, Transform pose, @Nullable Brightness light) {
    display.setVisibleByDefault(false);
    display.setPersistent(false);
    display.setGravity(false);
    display.setInvulnerable(true);
    display.setSilent(true);
    Integrations.excludeFromStacking(display);
    display.setShadowRadius(0F);
    display.setViewRange((float) Math.max(1D, reach / 48D));
    display.setBrightness(light);
    display.setInterpolationDuration(0);
    display.setTransform(pose);
  }

  private <T extends DisplayRef> @Nullable T adopt(@Nullable T part, Transform pose) {
    if (part == null) {
      return null;
    }
    if (closed) {
      part.remove();
      return null;
    }
    parts.add(part);
    aims.put(part, new Aim(pose, AdaptApi.clock().tick()));
    if (!viewers.isEmpty()) {
      shownAt.put(part, AdaptApi.clock().tick());
      charge(viewers.size());
    }
    for (UUID id : viewers) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> show(player, part));
      }
    }
    return part;
  }

  private void show(PlayerRef player, DisplayRef part) {
    if (!closed && player.isOnline() && part.isValid()) {
      AdaptApi.platform().viewers().showEntity(player, part);
    }
  }
}
