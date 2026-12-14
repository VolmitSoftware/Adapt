package art.arcane.adapt.content.golem.node;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * The work areas of a crook holder's own nodes nearby, nearest first, drawn through {@link NodeRanges}; the area being
 * edited is drawn as such, and one area is drawn in full ({@link #focus}). A client that draws areas itself gets more
 * of them than one shown display entities.
 */
public final class NodeOutline {
  public static final String CHANNEL = "golemancy-node-outline";
  public static final int DURATION_TICKS = 200;
  static final int MAX_DRAWN = 24;
  static final int MAX_DISPLAYED = 6;
  private static final double RANGE = 32D;
  private static final long TICK_MILLIS = 50L;
  private static final int REFRESH_MARGIN_TICKS = 10;

  private final NodeRanges ranges;
  private final LongSupplier clock;
  private final Map<UUID, Map<NodeKey, Outlined>> outlined = new ConcurrentHashMap<>();
  private final Map<UUID, NodeKey> selected = new ConcurrentHashMap<>();

  public NodeOutline() {
    this(new NodeRanges(CHANNEL), System::currentTimeMillis);
  }

  NodeOutline(NodeRanges ranges, LongSupplier clock) {
    this.ranges = Objects.requireNonNull(ranges);
    this.clock = Objects.requireNonNull(clock);
  }

  public void update(PlayerRef viewer, NodeIndex index, int pollTicks) {
    UUID viewerId = viewer.uuid();
    Loc location = viewer.location();
    NodeKey editing = selected.get(viewerId);
    List<NodeIndex.Entry> nearby = new ArrayList<>(index.near(viewer.world().uid(), location.x(), location.y(), location.z(), RANGE));
    nearby.removeIf((NodeIndex.Entry entry) -> !entry.record().owner().equals(viewerId));
    nearby.sort(Comparator.comparing((NodeIndex.Entry entry) -> !entry.key().equals(editing))
        .thenComparingDouble((NodeIndex.Entry entry) -> entry.key().distanceSquared(location.x(), location.y(), location.z())));
    boolean draws = MarkPort.current().renders(viewer);
    int limit = draws ? MAX_DRAWN : MAX_DISPLAYED;
    Map<NodeKey, Outlined> previous = outlined.computeIfAbsent(viewerId, (UUID ignored) -> new HashMap<>());
    Map<NodeKey, Outlined> next = new HashMap<>();
    long now = clock.getAsLong();
    List<NodeIndex.Entry> drawn = nearby.subList(0, Math.min(limit, nearby.size()));
    NodeKey focus = draws ? null : focus(drawn, editing, location);
    for (NodeIndex.Entry entry : drawn) {
      boolean edited = entry.key().equals(editing);
      boolean focused = entry.key().equals(focus);
      Outlined shown = previous.get(entry.key());
      if (shown == null || shown.edited() != edited || shown.focused() != focused || !sameShape(shown.record(), entry.record())
          || now >= shown.expiresAt() - (pollTicks + REFRESH_MARGIN_TICKS) * TICK_MILLIS) {
        shown = new Outlined(entry.key(), entry.record(), now + DURATION_TICKS * TICK_MILLIS, edited, focused);
        show(viewer, shown);
      }
      next.put(entry.key(), shown);
    }
    for (NodeKey key : previous.keySet()) {
      if (!next.containsKey(key)) {
        ranges.clear(viewerId, key(key));
      }
    }
    outlined.put(viewerId, next);
  }

  public void forget(UUID viewer) {
    selected.remove(viewer);
    if (outlined.remove(viewer) != null) {
      ranges.clearViewer(viewer);
    }
  }

  public void shutdown() {
    selected.clear();
    outlined.clear();
    if (AdaptApi.isRunning()) {
      ranges.clearAll();
    }
  }

  public void select(UUID viewer, NodeKey key) {
    if (key == null) {
      selected.remove(viewer);
    } else {
      selected.put(viewer, key);
    }
  }

  /**
   * The area drawn in full: the one being edited, else the smallest one the viewer stands in, else the nearest.
   * {@code drawn} is nearest first.
   */
  static NodeKey focus(List<NodeIndex.Entry> drawn, NodeKey editing, Loc viewer) {
    NodeKey inside = null;
    int smallest = Integer.MAX_VALUE;
    for (NodeIndex.Entry entry : drawn) {
      if (entry.key().equals(editing)) {
        return editing;
      }
      NodeCuboid area = NodeArea.area(entry.record());
      int[] center = NodeArea.center(entry.key());
      double x = viewer.x() - center[0];
      double y = viewer.y() - center[1];
      double z = viewer.z() - center[2];
      boolean within = x >= area.minX() && x < area.minX() + area.spanX() && y >= area.minY() && y < area.minY() + area.spanY()
          && z >= area.minZ() && z < area.minZ() + area.spanZ();
      if (within && area.volume() < smallest) {
        smallest = area.volume();
        inside = entry.key();
      }
    }
    if (inside != null) {
      return inside;
    }
    return drawn.isEmpty() ? null : drawn.getFirst().key();
  }

  /** Shows the area as the node works it, or while edited as stored, standing on the block the node faces. */
  private void show(PlayerRef viewer, Outlined target) {
    NodeCuboid area = target.edited() ? target.record().area() : NodeArea.area(target.record());
    int[] center = NodeArea.center(target.key());
    ranges.show(viewer, key(target.key()), new Loc(viewer.world(), center[0], center[1], center[2]),
        new Vec3(area.minX(), area.minY(), area.minZ()), new Vec3(area.spanX(), area.spanY(), area.spanZ()),
        target.record().channel(), target.edited(), target.focused(), DURATION_TICKS);
  }

  private static String key(NodeKey key) {
    return key.x() + ":" + key.y() + ":" + key.z() + ":" + key.face();
  }

  private static boolean sameShape(NodeRecord drawn, NodeRecord current) {
    return drawn.area().equals(current.area()) && drawn.channel() == current.channel();
  }

  record Outlined(NodeKey key, NodeRecord record, long expiresAt, boolean edited, boolean focused) {
  }
}
