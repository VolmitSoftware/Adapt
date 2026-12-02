package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.viewer.GlowColor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Outlines one ability keeps for each viewer: each refresh sets the entities given and lifts the ones no longer in it.
 * A viewer whose client draws marks gets client outlines, seen through walls, instead of team glow.
 */
final class ViewerGlows {
  private static final int MARK_TICKS = 40;
  private final GlowLayer layer;
  private final Map<UUID, Map<UUID, EntityRef>> shown = new ConcurrentHashMap<>();

  ViewerGlows(String name, int priority) {
    layer = new GlowLayer(Id.adapt("glow/" + name), priority);
  }

  /** Outlines exactly {@code entities} for the viewer in {@code color}. */
  void show(PlayerRef viewer, Map<UUID, EntityRef> entities, GlowColor color) {
    if (MarkPort.current().renders(viewer)) {
      Map<UUID, EntityRef> before = shown.getOrDefault(viewer.uuid(), Map.of());
      for (UUID old : before.keySet()) {
        if (!entities.containsKey(old)) {
          MarkPort.current().clearViewerKey(layer.id().toString(), old.toString(), viewer.uuid());
        }
      }
      for (Map.Entry<UUID, EntityRef> entity : entities.entrySet()) {
        MarkPort.current().entity(layer.id().toString(), entity.getKey().toString(), viewer, entity.getValue(),
            StealthFx.outline(rgb(color)), MARK_TICKS);
      }
      shown.put(viewer.uuid(), new HashMap<>(entities));
      return;
    }
    ViewerGlowPort glow = ViewerGlowPort.current();
    if (!glow.isAvailable()) {
      return;
    }
    Map<UUID, EntityRef> before = shown.getOrDefault(viewer.uuid(), Map.of());
    for (Map.Entry<UUID, EntityRef> old : before.entrySet()) {
      if (!entities.containsKey(old.getKey())) {
        glow.unset(layer, old.getValue(), viewer);
      }
    }
    for (EntityRef entity : entities.values()) {
      glow.set(layer, entity, viewer, color);
    }
    shown.put(viewer.uuid(), new HashMap<>(entities));
  }

  /** Lifts every outline the viewer sees from this ability. */
  void clear(PlayerRef viewer) {
    MarkPort.current().clearViewer(layer.id().toString(), viewer.uuid());
    Map<UUID, EntityRef> before = shown.remove(viewer.uuid());
    if (before == null || !ViewerGlowPort.current().isAvailable()) {
      return;
    }
    for (EntityRef entity : before.values()) {
      ViewerGlowPort.current().unset(layer, entity, viewer);
    }
  }

  /** The exact colour of a team glow colour. */
  static Rgb rgb(GlowColor color) {
    switch (color) {
      case GOLD:
        return new Rgb(255, 170, 0);
      case RED:
        return new Rgb(255, 85, 85);
      case AQUA:
        return new Rgb(85, 255, 255);
      case GRAY:
        return new Rgb(170, 170, 170);
      case BLUE:
        return new Rgb(85, 85, 255);
      case GREEN:
        return new Rgb(85, 255, 85);
      case YELLOW:
        return new Rgb(255, 255, 85);
      case LIGHT_PURPLE:
        return new Rgb(255, 85, 255);
      default:
        return new Rgb(255, 255, 255);
    }
  }

  boolean showing(UUID viewer) {
    return shown.containsKey(viewer);
  }

  void close() {
    shown.clear();
    MarkPort.current().clearChannel(layer.id().toString());
    if (ViewerGlowPort.current().isAvailable()) {
      ViewerGlowPort.current().clearLayer(layer);
    }
  }
}
