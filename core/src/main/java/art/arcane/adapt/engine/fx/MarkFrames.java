package art.arcane.adapt.engine.fx;

import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/** Marks as {@link FxFrame.Mark} frames to viewers whose client negotiated {@code MARKS}, on either tier. */
public final class MarkFrames implements MarkPort {
  public static final MarkFrames INSTANCE = new MarkFrames();
  private static final long NANOS_PER_TICK = 50_000_000L;
  private static final int PURGE_INTERVAL = 256;
  /** A box carrying a block state draws that block with no outline; the colour is unused. */
  private static final MarkStyle SOLID = new MarkStyle(new Rgb(255, 255, 255), 1.0F, 0.0F, true, false);

  private final Map<Key, Shown> shown = new ConcurrentHashMap<>();
  private final AtomicInteger puts = new AtomicInteger();

  private MarkFrames() {
  }

  /** Whether marks reach this viewer: a fidelity transport is installed and the client negotiated marks. */
  public static boolean renders(UUID viewerId) {
    return viewerId != null && FidelityChannels.has(viewerId, FidelityProtocol.MARKS);
  }

  @Override
  public boolean renders(PlayerRef viewer) {
    return viewer != null && viewer.isOnline() && renders(viewer.uuid());
  }

  @Override
  public boolean box(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, MarkStyle style,
                     int durationTicks) {
    return cuboid(FxFrame.Mark.Kind.BOX, channel, key, viewer, minimum, size, style, durationTicks);
  }

  @Override
  public boolean area(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, MarkStyle style,
                      int durationTicks) {
    return cuboid(FxFrame.Mark.Kind.AREA, channel, key, viewer, minimum, size, style, durationTicks);
  }

  private boolean cuboid(FxFrame.Mark.Kind kind, String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size,
                         MarkStyle style, int durationTicks) {
    if (size == null || !size.isFinite() || size.x() <= 0D || size.y() <= 0D || size.z() <= 0D) {
      return false;
    }
    return send(channel, key, viewer, minimum, kind, minimum == null ? null : minimum.position(),
        size, FxFrame.NO_ENTITY, "", style, durationTicks);
  }

  @Override
  public boolean line(String channel, String key, PlayerRef viewer, Loc start, Loc end, MarkStyle style,
                      int durationTicks) {
    if (start == null || end == null || !start.sameWorld(end)) {
      return false;
    }
    return send(channel, key, viewer, start, FxFrame.Mark.Kind.LINE, start.position(), end.position(),
        FxFrame.NO_ENTITY, "", style, durationTicks);
  }

  @Override
  public boolean ghost(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                       MarkStyle style, int durationTicks) {
    if (block == null || location == null) {
      return false;
    }
    return send(channel, key, viewer, location, FxFrame.Mark.Kind.GHOST, location.blockPos().corner(), Vec3.ZERO,
        FxFrame.NO_ENTITY, stateString(block), style, durationTicks);
  }

  @Override
  public boolean solid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, BlockStateRef block,
                       int durationTicks) {
    if (block == null || size == null || !size.isFinite() || size.x() <= 0D || size.y() <= 0D || size.z() <= 0D) {
      return false;
    }
    return send(channel, key, viewer, minimum, FxFrame.Mark.Kind.BOX, minimum == null ? null : minimum.position(),
        size, FxFrame.NO_ENTITY, stateString(block), SOLID, durationTicks);
  }

  @Override
  public boolean entity(String channel, String key, PlayerRef viewer, EntityRef entity, MarkStyle style,
                        int durationTicks) {
    if (entity == null || !entity.isValid()) {
      return false;
    }
    return send(channel, key, viewer, entity.location(), FxFrame.Mark.Kind.ENTITY, Vec3.ZERO, Vec3.ZERO,
        entity.entityId(), "", style, durationTicks);
  }

  @Override
  public boolean text(String channel, String key, PlayerRef viewer, Loc location, String text, MarkStyle style,
                      int durationTicks) {
    if (location == null || text == null || text.isEmpty()) {
      return false;
    }
    return send(channel, key, viewer, location, FxFrame.Mark.Kind.TEXT, location.position(), Vec3.ZERO,
        FxFrame.NO_ENTITY, "", style, durationTicks, text, 0.0F);
  }

  @Override
  public boolean entityText(String channel, String key, PlayerRef viewer, EntityRef entity, List<String> lines,
                            MarkStyle style, int durationTicks) {
    if (entity == null || !entity.isValid() || lines == null || lines.isEmpty()) {
      return false;
    }
    return send(channel, key, viewer, entity.location(), FxFrame.Mark.Kind.TEXT, Vec3.ZERO, Vec3.ZERO,
        entity.entityId(), "", style, durationTicks, String.join("\n", lines), 0.0F);
  }

  @Override
  public boolean healthBar(String channel, String key, PlayerRef viewer, EntityRef entity, double notch,
                           MarkStyle style, int durationTicks) {
    if (entity == null || !entity.isValid() || !Double.isFinite(notch)) {
      return false;
    }
    return send(channel, key, viewer, entity.location(), FxFrame.Mark.Kind.HEALTH_BAR, Vec3.ZERO, Vec3.ZERO,
        entity.entityId(), "", style, durationTicks, null, (float) Math.max(0.0D, Math.min(1.0D, notch)));
  }

  @Override
  public boolean pointer(String channel, String key, PlayerRef viewer, Loc target, Pointer kind, MarkStyle style,
                         int durationTicks) {
    if (target == null || kind == null) {
      return false;
    }
    FxFrame.Mark.Kind wire = kind == Pointer.COMPASS_STRIP ? FxFrame.Mark.Kind.COMPASS : FxFrame.Mark.Kind.EDGE;
    return send(channel, key, viewer, target, wire, target.position(), Vec3.ZERO, FxFrame.NO_ENTITY, "", style,
        durationTicks, null, 0.0F);
  }

  /** True while the mark under {@code channel} and {@code key} is shown to the viewer at the block of {@code at}. */
  public boolean isShowing(String channel, String key, UUID viewerId, Loc at) {
    if (channel == null || key == null || viewerId == null || at == null) {
      return false;
    }
    Shown entry = shown.get(new Key(channel, key, viewerId));
    return entry != null && !entry.expired(System.nanoTime()) && entry.block().equals(at.blockPos())
        && entry.world().equals(at.world());
  }

  /** Whether any mark is recorded for the viewer under {@code channel} and {@code key}. */
  public boolean has(String channel, String key, UUID viewerId) {
    Shown entry = shown.get(new Key(channel, key, viewerId));
    return entry != null && !entry.expired(System.nanoTime());
  }

  @Override
  public void clearViewer(String channel, UUID viewerId) {
    if (channel == null || viewerId == null) {
      return;
    }
    shown.keySet().removeIf((Key entry) -> entry.channel().equals(channel) && entry.viewerId().equals(viewerId));
    clearFrame(viewerId, channel, "");
  }

  @Override
  public void clearViewerKey(String channel, String key, UUID viewerId) {
    if (channel == null || key == null || viewerId == null) {
      return;
    }
    shown.remove(new Key(channel, key, viewerId));
    clearFrame(viewerId, channel, key);
  }

  @Override
  public void clearChannel(String channel) {
    if (channel == null) {
      return;
    }
    Set<UUID> viewers = new HashSet<>();
    remove((Key entry) -> entry.channel().equals(channel), viewers);
    for (UUID viewerId : viewers) {
      clearFrame(viewerId, channel, "");
    }
  }

  /** Forgets every mark of a viewer who left; nothing is sent. */
  public void discardViewer(UUID viewerId) {
    if (viewerId != null) {
      shown.keySet().removeIf((Key entry) -> entry.viewerId().equals(viewerId));
    }
  }

  /** The id and properties of a block state as {@code ns:path[name=value,...]}, properties sorted by name. */
  public static String stateString(BlockStateRef block) {
    StringBuilder text = new StringBuilder(block.type().toString());
    Map<String, String> properties = block.properties();
    if (properties == null || properties.isEmpty()) {
      return text.toString();
    }
    text.append('[');
    boolean first = true;
    for (Map.Entry<String, String> property : new TreeMap<>(properties).entrySet()) {
      if (!first) {
        text.append(',');
      }
      text.append(property.getKey()).append('=').append(property.getValue());
      first = false;
    }
    return text.append(']').toString();
  }

  /** Sends one mark frame without recording it, for callers that keep their own state. */
  static boolean sendFrame(UUID viewerId, FxFrame.Mark frame) {
    if (!renders(viewerId)) {
      return false;
    }
    FidelityChannels.send(viewerId, frame, FxPriority.GAMEPLAY);
    return true;
  }

  static void clearFrame(UUID viewerId, String channel, String key) {
    if (renders(viewerId)) {
      FidelityChannels.send(viewerId, new FxFrame.MarkClear(channel, key), FxPriority.GAMEPLAY);
    }
  }

  private boolean send(String channel, String key, PlayerRef viewer, Loc at, FxFrame.Mark.Kind kind, Vec3 a, Vec3 b,
                       int entityId, String blockState, MarkStyle style, int durationTicks) {
    return send(channel, key, viewer, at, kind, a, b, entityId, blockState, style, durationTicks, null, 0.0F);
  }

  private boolean send(String channel, String key, PlayerRef viewer, Loc at, FxFrame.Mark.Kind kind, Vec3 a, Vec3 b,
                       int entityId, String blockState, MarkStyle style, int durationTicks, String text,
                       float value) {
    if (channel == null || key == null || style == null || at == null || a == null || !renders(viewer)) {
      return false;
    }
    WorldRef world = at.world();
    if (world == null || !world.equals(viewer.world())) {
      return false;
    }
    int ticks = Math.max(0, durationTicks);
    FxFrame.Mark frame = new FxFrame.Mark(channel, key, kind, a, b, entityId, blockState, style.color().packed(),
        clamp(style.alpha()), Math.max(0.0F, style.width()), style.filled(), style.throughWalls(), ticks, text, value);
    FidelityChannels.send(viewer.uuid(), frame, FxPriority.GAMEPLAY);
    long now = System.nanoTime();
    long expires = ticks == 0 ? Long.MAX_VALUE : now + (ticks * NANOS_PER_TICK);
    shown.put(new Key(channel, key, viewer.uuid()), new Shown(world, at.blockPos(), expires));
    if (puts.incrementAndGet() % PURGE_INTERVAL == 0) {
      shown.values().removeIf((Shown entry) -> entry.expired(now));
    }
    return true;
  }

  private void remove(Predicate<Key> matches, Set<UUID> viewers) {
    for (Key entry : List.copyOf(shown.keySet())) {
      if (matches.test(entry) && shown.remove(entry) != null) {
        viewers.add(entry.viewerId());
      }
    }
  }

  private static float clamp(float alpha) {
    return Float.isFinite(alpha) ? Math.max(0.0F, Math.min(1.0F, alpha)) : 1.0F;
  }

  private record Key(String channel, String key, UUID viewerId) {
  }

  private record Shown(WorldRef world, BlockPos block, long expiresAt) {
    boolean expired(long now) {
      return expiresAt != Long.MAX_VALUE && now - expiresAt > 0L;
    }
  }
}
