package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.platform.world.BlockRef;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Tracks a reveal from the sonar delay through display expiry, without retaining players or worlds. */
final class QuarryMarkers {
  private final Map<Spot, Set<Marker>> byBlock = new HashMap<>();
  private final Map<UUID, Set<Marker>> byViewer = new HashMap<>();
  private boolean closed;

  synchronized Marker reserve(UUID viewer, UUID world, int x, int y, int z) {
    if (closed) {
      return null;
    }
    Marker marker = new Marker(viewer, new Spot(world, x, y, z));
    byBlock.computeIfAbsent(marker.spot, ignored -> new HashSet<>()).add(marker);
    byViewer.computeIfAbsent(viewer, ignored -> new HashSet<>()).add(marker);
    return marker;
  }

  synchronized boolean current(Marker marker) {
    Set<Marker> markers = byBlock.get(marker.spot);
    return markers != null && markers.contains(marker);
  }

  synchronized boolean shown(Marker marker, Renderer renderer) {
    if (!current(marker)) {
      return false;
    }
    marker.renderer = renderer;
    return true;
  }

  synchronized Set<Clear> broken(BlockRef block) {
    if (byBlock.isEmpty()) {
      return Set.of();
    }
    Set<Marker> removed = byBlock.remove(new Spot(block.world().uid(), block.x(), block.y(), block.z()));
    if (removed == null) {
      return Set.of();
    }
    // Several scans can renew the same outline before the first expiry. It still needs just one clear.
    Set<Clear> clears = new HashSet<>();
    for (Marker marker : removed) {
      unlink(byViewer, marker.viewer, marker);
      if (marker.renderer != null) {
        clears.add(marker.clear(marker.renderer));
      }
    }
    return clears;
  }

  synchronized void discard(Marker marker) {
    unlink(byBlock, marker.spot, marker);
    unlink(byViewer, marker.viewer, marker);
  }

  synchronized void clear(UUID viewer) {
    Set<Marker> removed = byViewer.remove(viewer);
    if (removed != null) {
      for (Marker marker : removed) {
        unlink(byBlock, marker.spot, marker);
      }
    }
  }

  synchronized void close() {
    closed = true;
    byBlock.clear();
    byViewer.clear();
  }

  private static <K> void unlink(Map<K, Set<Marker>> index, K key, Marker marker) {
    Set<Marker> markers = index.get(key);
    if (markers != null && markers.remove(marker) && markers.isEmpty()) {
      index.remove(key);
    }
  }

  enum Renderer {
    MARK, DISPLAY
  }

  record Clear(UUID viewer, Spot spot, Renderer renderer) {
  }

  record Spot(UUID world, int x, int y, int z) {
    String key() {
      return "ore-" + x + ":" + y + ":" + z;
    }
  }

  // Identity distinguishes successive reveals so an old expiry cannot discard a newer marker.
  static final class Marker {
    private final UUID viewer;
    private final Spot spot;
    private Renderer renderer;

    private Marker(UUID viewer, Spot spot) {
      this.viewer = viewer;
      this.spot = spot;
    }

    Clear clear(Renderer renderer) {
      return new Clear(viewer, spot, renderer);
    }
  }
}
