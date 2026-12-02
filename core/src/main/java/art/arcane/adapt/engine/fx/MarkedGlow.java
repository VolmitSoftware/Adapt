package art.arcane.adapt.engine.fx;

import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.GlowColor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Layered glow as exact-colour entity outlines for viewers who draw marks; every other viewer gets the wrapped port.
 */
final class MarkedGlow implements ViewerGlowPort {
  static final String CHANNEL = "adapt:glow";

  private final ViewerGlowPort delegate;
  private final Map<GlowKey, GlowState> glows = new HashMap<>();

  MarkedGlow(ViewerGlowPort delegate) {
    this.delegate = delegate;
  }

  ViewerGlowPort delegate() {
    return delegate;
  }

  @Override
  public boolean isAvailable() {
    return delegate.isAvailable();
  }

  @Override
  public boolean set(GlowLayer layer, EntityRef entity, PlayerRef viewer, GlowColor color) {
    if (color != null && viewer != null && MarkFrames.renders(viewer.uuid())) {
      return setMarked(layer, entity, viewer, rgb(color));
    }
    return delegate.set(layer, entity, viewer, color);
  }

  @Override
  public boolean set(GlowLayer layer, EntityRef entity, PlayerRef viewer, Rgb color) {
    if (color != null && viewer != null && MarkFrames.renders(viewer.uuid())) {
      return setMarked(layer, entity, viewer, color);
    }
    return delegate.set(layer, entity, viewer, color);
  }

  @Override
  public boolean unset(GlowLayer layer, EntityRef entity, PlayerRef viewer) {
    return entity != null && unset(layer, entity.uuid(), entity.entityId(), viewer);
  }

  @Override
  public boolean unset(GlowLayer layer, UUID targetId, int runtimeEntityId, PlayerRef viewer) {
    if (layer == null || targetId == null || viewer == null) {
      return false;
    }
    if (unsetMarked(layer, targetId, runtimeEntityId, viewer.uuid())) {
      return true;
    }
    return delegate.unset(layer, targetId, runtimeEntityId, viewer);
  }

  @Override
  public void clearLayer(GlowLayer layer) {
    if (layer == null) {
      return;
    }
    List<GlowKey> touched = new ArrayList<>();
    synchronized (this) {
      for (Map.Entry<GlowKey, GlowState> entry : glows.entrySet()) {
        if (entry.getValue().colors.containsKey(layer)) {
          touched.add(entry.getKey());
        }
      }
    }
    for (GlowKey key : touched) {
      GlowState state;
      synchronized (this) {
        state = glows.get(key);
      }
      if (state != null) {
        unsetMarked(layer, key.targetId(), state.runtimeEntityId, key.viewerId());
      }
    }
    delegate.clearLayer(layer);
  }

  @Override
  public void discardViewer(UUID viewerId) {
    if (viewerId != null) {
      synchronized (this) {
        glows.keySet().removeIf((GlowKey key) -> key.viewerId().equals(viewerId));
      }
    }
    delegate.discardViewer(viewerId);
  }

  /** The RGB the vanilla client draws for a team colour. */
  static Rgb rgb(GlowColor color) {
    return switch (color) {
      case BLACK -> Rgb.of(0x000000);
      case DARK_BLUE -> Rgb.of(0x0000AA);
      case DARK_GREEN -> Rgb.of(0x00AA00);
      case DARK_AQUA -> Rgb.of(0x00AAAA);
      case DARK_RED -> Rgb.of(0xAA0000);
      case DARK_PURPLE -> Rgb.of(0xAA00AA);
      case GOLD -> Rgb.of(0xFFAA00);
      case GRAY -> Rgb.of(0xAAAAAA);
      case DARK_GRAY -> Rgb.of(0x555555);
      case BLUE -> Rgb.of(0x5555FF);
      case GREEN -> Rgb.of(0x55FF55);
      case AQUA -> Rgb.of(0x55FFFF);
      case RED -> Rgb.of(0xFF5555);
      case LIGHT_PURPLE -> Rgb.of(0xFF55FF);
      case YELLOW -> Rgb.of(0xFFFF55);
      case WHITE -> Rgb.of(0xFFFFFF);
    };
  }

  private synchronized boolean setMarked(GlowLayer layer, EntityRef entity, PlayerRef viewer, Rgb color) {
    if (layer == null || entity == null) {
      return false;
    }
    GlowKey key = new GlowKey(viewer.uuid(), entity.uuid());
    GlowState state = glows.get(key);
    if (state == null || state.runtimeEntityId != entity.entityId()) {
      state = new GlowState(entity.entityId());
      glows.put(key, state);
    }
    Rgb previous = state.visibleColor();
    state.colors.put(layer, color);
    Rgb desired = state.visibleColor();
    if (!desired.equals(previous)) {
      outline(key, state.runtimeEntityId, desired);
    }
    return true;
  }

  private synchronized boolean unsetMarked(GlowLayer layer, UUID targetId, int runtimeEntityId, UUID viewerId) {
    GlowKey key = new GlowKey(viewerId, targetId);
    GlowState state = glows.get(key);
    if (state == null || state.runtimeEntityId != runtimeEntityId) {
      return false;
    }
    Rgb previous = state.visibleColor();
    if (state.colors.remove(layer) == null) {
      return true;
    }
    if (state.colors.isEmpty()) {
      glows.remove(key);
      MarkFrames.clearFrame(viewerId, CHANNEL, targetId.toString());
      return true;
    }
    Rgb desired = state.visibleColor();
    if (!desired.equals(previous)) {
      outline(key, runtimeEntityId, desired);
    }
    return true;
  }

  private static void outline(GlowKey key, int runtimeEntityId, Rgb color) {
    MarkFrames.sendFrame(key.viewerId(), new FxFrame.Mark(CHANNEL, key.targetId().toString(), FxFrame.Mark.Kind.ENTITY,
        Vec3.ZERO, Vec3.ZERO, runtimeEntityId, "", color.packed(), 1.0F, 2.0F, false, true, 0));
  }

  private record GlowKey(UUID viewerId, UUID targetId) {
  }

  private static final class GlowState {
    private final int runtimeEntityId;
    private final Map<GlowLayer, Rgb> colors = new HashMap<>();

    private GlowState(int runtimeEntityId) {
      this.runtimeEntityId = runtimeEntityId;
    }

    private Rgb visibleColor() {
      GlowLayer visible = null;
      for (GlowLayer layer : colors.keySet()) {
        if (visible == null || layer.outranks(visible)) {
          visible = layer;
        }
      }
      return visible == null ? null : colors.get(visible);
    }
  }
}
