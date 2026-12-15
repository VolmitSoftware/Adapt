package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.VirtualPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class PacketPlayerDecoy {
  private final VirtualPlayer nativePlayer;
  private final UUID ownerId;
  private final long removeTabAt;
  private final int tabListRemoveDelayTicks;
  private final Map<UUID, PlayerRef> knownViewers;
  private final Map<EquipmentSlot, ItemRef> held = new ConcurrentHashMap<>();
  private Hand using;
  private boolean removedFromTab;
  private long lastPositionSyncAt;
  private double lastX;
  private double lastY;
  private double lastZ;
  private float lastYaw;
  private float lastPitch;
  private int lookCursor;
  private int pendingLooks;
  private float facingYaw = Float.NaN;
  private float facingPitch = Float.NaN;

  PacketPlayerDecoy(VirtualPlayer nativePlayer, UUID ownerId, int tabListRemoveDelayTicks) {
    this.nativePlayer = nativePlayer;
    this.ownerId = ownerId;
    this.removeTabAt = tabRemovalDeadline(System.currentTimeMillis(), tabListRemoveDelayTicks);
    this.tabListRemoveDelayTicks = tabListRemoveDelayTicks;
    this.knownViewers = new ConcurrentHashMap<>();
    this.removedFromTab = false;
    this.lastPositionSyncAt = 0L;
    this.lastX = Double.NaN;
    this.lastY = Double.NaN;
    this.lastZ = Double.NaN;
    this.lastYaw = Float.NaN;
    this.lastPitch = Float.NaN;
    this.lookCursor = 0;
  }

  static long tabRemovalDeadline(long now, int delayTicks) {
    return delayTicks < 0 ? -1L : now + (delayTicks * 50L);
  }

  public void refresh(Loc anchor, Loc ownerEye, boolean onGround, Collection<PlayerRef> trackedViewers, int maxViewers,
                      int maxViewerAdds, int maxLookUpdates) {
    // Use the snapshot from the owner's region. The anchor may be on a different region thread.
    boolean inside = anchor.sameWorld(ownerEye) && Decoy.obscuresView(ownerEye.x() - anchor.x(),
        ownerEye.y() - anchor.y(), ownerEye.z() - anchor.z());
    refreshViewerState(trackedViewers, maxViewers, maxViewerAdds, inside);
    tick();
    syncToAnchor(anchor, onGround);
    face(anchor, maxLookUpdates);
  }

  private void tick() {
    if (removeTabAt < 0 || removedFromTab || System.currentTimeMillis() < removeTabAt) {
      return;
    }

    for (PlayerRef viewer : spawnedViewerPlayers()) {
      nativePlayer.removeFromTab(viewer);
    }

    removedFromTab = true;
  }

  // All observers see the same stance, even the owner standing behind a hunter.
  private void face(Loc origin, int maxUpdates) {
    if (!Float.isFinite(facingYaw) || Math.abs(origin.yaw() - facingYaw) >= 0.8F
        || Math.abs(origin.pitch() - facingPitch) >= 0.8F) {
      facingYaw = origin.yaw();
      facingPitch = origin.pitch();
      pendingLooks = knownViewers.size();
    }
    if (pendingLooks <= 0) {
      return;
    }
    List<PlayerRef> viewers = spawnedViewerPlayers();
    pendingLooks = Math.min(pendingLooks, viewers.size());
    if (pendingLooks == 0) {
      return;
    }
    int updates = Math.min(Math.max(1, maxUpdates), pendingLooks);
    pendingLooks -= updates;
    int start = Math.floorMod(lookCursor, viewers.size());
    for (int offset = 0; offset < updates; offset++) {
      PlayerRef viewer = viewers.get((start + offset) % viewers.size());
      AdaptApi.scheduler().runEntity(viewer, () -> nativePlayer.look(origin.yaw(), origin.pitch(), viewer));
    }
    lookCursor = (start + updates) % viewers.size();
  }

  void hold(Hand hand, ItemRef item) {
    held.put(hand.slot(), item);
    for (PlayerRef viewer : spawnedViewerPlayers()) {
      sendEquipment(viewer, Map.of(hand.slot(), item));
    }
  }

  private void sendEquipment(PlayerRef viewer, Map<EquipmentSlot, ItemRef> gear) {
    AdaptApi.scheduler().runEntity(viewer, () -> nativePlayer.equipment(gear, List.of(viewer)));
  }

  void use(Hand hand) {
    if (using == hand) {
      return;
    }
    Hand previous = using;
    using = hand;
    for (PlayerRef viewer : spawnedViewerPlayers()) {
      sendUse(viewer, previous, hand);
    }
  }

  private void sendUse(PlayerRef viewer, Hand previous, Hand current) {
    AdaptApi.scheduler().runEntity(viewer, () -> {
      if (previous != null) {
        nativePlayer.useItem(previous, false, viewer);
      }
      if (current != null) {
        nativePlayer.useItem(current, true, viewer);
      }
    });
  }

  void swing(Hand hand) {
    for (PlayerRef viewer : spawnedViewerPlayers()) {
      AdaptApi.scheduler().runEntity(viewer, () -> nativePlayer.swing(hand, viewer));
    }
  }

  private void syncToAnchor(Loc anchor, boolean onGround) {
    long now = System.currentTimeMillis();
    double dx = Double.isFinite(lastX) ? anchor.x() - lastX : 1;
    double dy = Double.isFinite(lastY) ? anchor.y() - lastY : 1;
    double dz = Double.isFinite(lastZ) ? anchor.z() - lastZ : 1;
    double distanceSq = (dx * dx) + (dy * dy) + (dz * dz);
    float yawDiff = Float.isFinite(lastYaw) ? Math.abs(anchor.yaw() - lastYaw) : 360f;
    float pitchDiff = Float.isFinite(lastPitch) ? Math.abs(anchor.pitch() - lastPitch) : 360f;

    if (distanceSq < 0.0004 && yawDiff < 0.8f && pitchDiff < 0.8f && now - lastPositionSyncAt < 500L) {
      return;
    }

    if (nativePlayer.move(anchor, onGround, spawnedViewerPlayers())) {
      lastPositionSyncAt = now;
      lastX = anchor.x();
      lastY = anchor.y();
      lastZ = anchor.z();
      lastYaw = anchor.yaw();
      lastPitch = anchor.pitch();
    }
  }

  public void hitFrom(Loc source) {
    if (!Double.isFinite(lastX) || !Double.isFinite(lastZ)) {
      nativePlayer.hurt(0f, spawnedViewerPlayers());
      return;
    }

    double dx = source.x() - lastX;
    double dz = source.z() - lastZ;
    float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
    nativePlayer.hurt(yaw, spawnedViewerPlayers());
  }

  public void destroy() {
    for (PlayerRef viewer : spawnedViewerPlayers()) {
      nativePlayer.destroy(viewer);
    }

    knownViewers.clear();
  }

  private void refreshViewerState(Collection<PlayerRef> trackedViewers, int maxViewers, int maxViewerAdds, boolean inside) {
    Set<UUID> trackedViewerIds = new HashSet<>();
    for (PlayerRef viewer : trackedViewers) {
      trackedViewerIds.add(viewer.uuid());
    }
    if (inside) {
      trackedViewerIds.remove(ownerId);
    }
    for (Map.Entry<UUID, PlayerRef> entry : knownViewers.entrySet()) {
      PlayerRef viewer = entry.getValue();
      if (viewer.isOnline() && trackedViewerIds.contains(entry.getKey())) {
        continue;
      }
      if (knownViewers.remove(entry.getKey(), viewer)) {
        destroyFor(viewer);
      }
    }

    int viewerLimit = Math.max(1, maxViewers);
    int remainingAdds = Math.max(1, maxViewerAdds);
    for (PlayerRef viewer : trackedViewers) {
      if (knownViewers.size() >= viewerLimit || remainingAdds <= 0) {
        return;
      }
      if (!trackedViewerIds.contains(viewer.uuid()) || !viewer.isOnline() || knownViewers.putIfAbsent(viewer.uuid(), viewer) != null) {
        continue;
      }

      spawnFor(viewer);
      remainingAdds--;
    }
  }

  private void destroyFor(PlayerRef viewer) {
    nativePlayer.destroy(viewer);
  }

  private void spawnFor(PlayerRef viewer) {
    nativePlayer.spawn(viewer);
    // The native spawn packet contains only the original position and equipment.
    lastPositionSyncAt = 0L;
    pendingLooks = knownViewers.size();
    if (!held.isEmpty()) {
      sendEquipment(viewer, Map.copyOf(held));
    }
    if (using != null) {
      sendUse(viewer, null, using);
    }

    if (removedFromTab) {
      AdaptApi.scheduler().runEntity(viewer, () -> removeLateViewerFromTab(viewer), Math.max(1, tabListRemoveDelayTicks));
    }
  }

  private void removeLateViewerFromTab(PlayerRef viewer) {
    if (!viewer.isOnline() || !viewer.equals(knownViewers.get(viewer.uuid()))) {
      return;
    }
    nativePlayer.removeFromTab(viewer);
  }

  private List<PlayerRef> spawnedViewerPlayers() {
    List<PlayerRef> viewers = new ArrayList<>(knownViewers.size());
    for (PlayerRef viewer : knownViewers.values()) {
      if (viewer.isOnline()) {
        viewers.add(viewer);
      }
    }

    return viewers;
  }
}
