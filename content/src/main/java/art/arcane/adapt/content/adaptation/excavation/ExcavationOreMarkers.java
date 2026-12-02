package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.api.world.BlockScan;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/**
 * Glowing ore outlines only their finder can see. Each marker is a temporary block display that removes itself after
 * its duration, when its finder stops qualifying, or when the owning adaptation closes.
 */
public final class ExcavationOreMarkers {
  private final Adaptation<?> owner;
  private final Predicate<PlayerRef> viewerQualifies;
  private final Map<UUID, DisplayHandle> activeMarkers = new ConcurrentHashMap<>();
  private final AtomicBoolean acceptingMarkers = new AtomicBoolean(true);
  private final Object markerLifecycleLock = new Object();

  public ExcavationOreMarkers(Adaptation<?> owner, Predicate<PlayerRef> viewerQualifies) {
    this.owner = owner;
    this.viewerQualifies = viewerQualifies;
  }

  /** The outline settings for one marker. {@code verify} drops the marker unless the ore is still in place. */
  public record Style(Rgb glow, float viewRange, int durationTicks, boolean verify) {
  }

  public void show(PlayerRef p, WorldRef world, BlockScan.Match match, Style style) {
    show(p, world, match, style, 0);
  }

  /**
   * As {@link #show(PlayerRef, WorldRef, BlockScan.Match, Style)}. A viewer whose client draws marks gets a
   * through-wall outline after {@code delayTicks}, when the sonar shell reaches the ore, and no entity at all.
   */
  public void show(PlayerRef p, WorldRef world, BlockScan.Match match, Style style, int delayTicks) {
    Loc markerLocation = new Loc(world, match.x(), match.y(), match.z());
    if (ExcavationFidelity.marks(p)) {
      if (delayTicks <= 0) {
        AdaptApi.scheduler().runAt(markerLocation, () -> outlineAtRegion(p, world, match, markerLocation, style));
      } else {
        AdaptApi.scheduler().runAt(markerLocation, () -> outlineAtRegion(p, world, match, markerLocation, style),
            delayTicks);
      }
      return;
    }
    AdaptApi.scheduler().runAt(markerLocation, () -> showAtRegion(p, world, match, markerLocation, style));
  }

  private void outlineAtRegion(PlayerRef p, WorldRef world, BlockScan.Match match, Loc markerLocation, Style style) {
    if (!acceptingMarkers.get() || !p.isOnline() || !viewerQualifies.test(p)
        || !world.isChunkLoaded(match.x() >> 4, match.z() >> 4)) {
      return;
    }
    String key = "ore-" + match.x() + ":" + match.y() + ":" + match.z();
    if (match.supplied()) {
      ExcavationFidelity.ghostOutline(channel(), key, p, markerLocation, style.glow(), style.durationTicks());
      return;
    }
    if (style.verify() && !world.blockAt(match.x(), match.y(), match.z()).type().equals(match.block())) {
      return;
    }
    ExcavationFidelity.outline(channel(), key, p, markerLocation, style.glow(), style.durationTicks());
  }

  private String channel() {
    return owner.getId().toString();
  }

  private void showAtRegion(PlayerRef p, WorldRef world, BlockScan.Match match, Loc markerLocation,
                            Style style) {
    if (!acceptingMarkers.get()) {
      return;
    }
    if (!world.isChunkLoaded(match.x() >> 4, match.z() >> 4)) {
      return;
    }
    if (style.verify() && !world.blockAt(match.x(), match.y(), match.z()).type().equals(match.block())) {
      return;
    }
    BlockStateRef block = AdaptApi.platform().host().items().blockState(match.block());
    if (block == null) {
      return;
    }

    BlockDisplayRef marker;
    try {
      marker = world.spawnBlockDisplay(markerLocation, block, (BlockDisplayRef display) -> {
        display.setPersistent(false);
        display.setInvulnerable(true);
        display.setGravity(false);
        display.setSilent(true);
        display.setVisibleByDefault(false);
        display.setViewRange(style.viewRange());
        display.setShadowRadius(0f);
        display.setBrightness(new Brightness(15, 15));
        display.setBlock(block);
        display.setGlowColorOverride(style.glow());
        display.setGlowing(true);
      });
    } catch (Throwable error) {
      AdaptApi.log().verbose("Failed to spawn glowing marker for " + owner.getId().toString() + ": "
          + error.getClass().getSimpleName()
          + (error.getMessage() == null ? "" : " - " + error.getMessage()));
      AdaptApi.log().error("ExcavationOreMarkers failed", error);
      return;
    }
    if (marker == null) {
      return;
    }

    UUID markerId = marker.uuid();
    DisplayHandle handle = new DisplayHandle(marker, markerLocation, p.uuid());
    synchronized (markerLifecycleLock) {
      if (!acceptingMarkers.get()) {
        removeDisplayOwned(marker);
        return;
      }
      activeMarkers.put(markerId, handle);
    }
    if (!AdaptApi.scheduler().runEntity(p, () -> showToPlayer(p, markerId, marker))) {
      remove(markerId);
      return;
    }
    if (!AdaptApi.scheduler().runEntity(marker, () -> removeOwned(markerId, marker), style.durationTicks())) {
      remove(markerId);
    }
  }

  private void showToPlayer(PlayerRef player, UUID markerId, BlockDisplayRef marker) {
    if (!player.isOnline() || !viewerQualifies.test(player) || !activeMarkers.containsKey(markerId)) {
      remove(markerId);
      return;
    }
    AdaptApi.platform().viewers().showEntity(player, marker);
  }

  /** Removes every marker shown to {@code playerId}. */
  public void clearFor(UUID playerId) {
    MarkPort.current().clearViewer(channel(), playerId);
    for (Map.Entry<UUID, DisplayHandle> entry : activeMarkers.entrySet()) {
      if (entry.getValue().owner().equals(playerId)) {
        remove(entry.getKey());
      }
    }
  }

  /** Stops tracking a display entity that the world removed. */
  public void forget(UUID entityId) {
    activeMarkers.remove(entityId);
  }

  /** Refuses new markers and removes every live one. */
  public void close() {
    acceptingMarkers.set(false);
    MarkPort.current().clearChannel(channel());
    List<DisplayHandle> handles;
    synchronized (markerLifecycleLock) {
      handles = List.copyOf(activeMarkers.values());
      activeMarkers.clear();
    }
    for (DisplayHandle handle : handles) {
      if (!AdaptApi.scheduler().runEntity(handle.display(), () -> removeDisplayOwned(handle.display()))) {
        AdaptApi.scheduler().runAt(handle.anchor(), () -> removeDisplayOwned(handle.display()));
      }
    }
  }

  private void remove(UUID markerId) {
    DisplayHandle handle = activeMarkers.remove(markerId);
    if (handle == null) {
      return;
    }
    if (!AdaptApi.scheduler().runEntity(handle.display(), () -> removeDisplayOwned(handle.display()))) {
      AdaptApi.scheduler().runAt(handle.anchor(), () -> removeDisplayOwned(handle.display()));
    }
  }

  private void removeOwned(UUID markerId, BlockDisplayRef marker) {
    activeMarkers.remove(markerId);
    removeDisplayOwned(marker);
  }

  private static void removeDisplayOwned(BlockDisplayRef marker) {
    if (marker.isValid()) {
      marker.remove();
    }
  }

  private record DisplayHandle(BlockDisplayRef display, Loc anchor, UUID owner) {
  }
}
