package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.viewer.GlowColor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Outlines one ability keeps for each viewer: each refresh sets the entities given and lifts the ones no longer in it.
 */
final class ViewerGlows {
  private final GlowLayer layer;
  private final Map<UUID, Map<UUID, EntityRef>> shown = new ConcurrentHashMap<>();

  ViewerGlows(String name, int priority) {
    layer = new GlowLayer(Id.adapt("glow/" + name), priority);
  }

  /** Outlines exactly {@code entities} for the viewer in {@code color}. */
  void show(PlayerRef viewer, Map<UUID, EntityRef> entities, GlowColor color) {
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
    Map<UUID, EntityRef> before = shown.remove(viewer.uuid());
    if (before == null || !ViewerGlowPort.current().isAvailable()) {
      return;
    }
    for (EntityRef entity : before.values()) {
      ViewerGlowPort.current().unset(layer, entity, viewer);
    }
  }

  boolean showing(UUID viewer) {
    return shown.containsKey(viewer);
  }

  void close() {
    shown.clear();
    if (ViewerGlowPort.current().isAvailable()) {
      ViewerGlowPort.current().clearLayer(layer);
    }
  }
}
