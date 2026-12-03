package art.arcane.adapt.pack.neighbor;

import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.pack.link.PackArtifact;
import art.arcane.adapt.pack.link.PackLink;
import art.arcane.adapt.pack.link.PackOffer;
import art.arcane.adapt.pack.link.PackState;
import art.arcane.adapt.pack.link.PackViewers;
import art.arcane.adapt.pack.link.PrivateNetworks;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Keeps the {@link BridgePack} built and on top for every player who loaded the Adapt pack. It is rebuilt when the
 * Adapt pack changes and when a look at the neighbour packs every {@link #POLL_MILLIS} finds one changed, sent to a
 * player once their client loaded the Adapt pack, taken away when they lose it, and sent again when another pack
 * loads after it, at most every {@link #RESTORE_MILLIS}. A first download that fails before any player loaded the
 * bridge stops it being offered until it changes. Thread-safe.
 */
public final class PackBridges {
  static final long POLL_MILLIS = 30_000L;
  static final long RESTORE_MILLIS = 30_000L;

  private final PackLink link;
  private final PackViewers viewers;
  private final NeighborPacks neighbors;
  private final Host host;
  private final LongSupplier clock;
  private final Object building = new Object();
  private final Set<UUID> loaded = new HashSet<>();
  private final Map<UUID, Holder> holders = new HashMap<>();
  private final Set<String> shaderWarned = new HashSet<>();
  private volatile PackArtifact pack;
  private PackArtifact builtFor;
  private List<NeighborPacks.Candidate> seen = List.of();
  private BridgePack.Own own;
  private PackArtifact ownFor;
  private PackArtifact bridge;
  private Hosted hosted;
  private boolean proven;
  private boolean refused;
  private ScheduledExecutorService scheduler;
  private Runnable unlistenLoaded;
  private Runnable unlistenLost;

  /** Where a bridge can be downloaded, and whether only players on a private network reach it. */
  public record Hosted(String url, boolean privateOnly) {
  }

  /** What serves the bridge. */
  public interface Host {
    /** Serves {@code bridge} and says where, or null when nothing on this server can serve it. */
    Hosted publish(PackArtifact bridge);

    /** Stops serving the bridge. */
    void withdraw();
  }

  public PackBridges(PackLink link, PackViewers viewers, NeighborPacks neighbors, Host host, LongSupplier clock) {
    this.link = Objects.requireNonNull(link, "link");
    this.viewers = Objects.requireNonNull(viewers, "viewers");
    this.neighbors = Objects.requireNonNull(neighbors, "neighbors");
    this.host = Objects.requireNonNull(host, "host");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  /** Starts following the viewers and looking at the neighbour packs. */
  public synchronized void start() {
    if (scheduler != null) {
      return;
    }
    follow();
    scheduler = Executors.newSingleThreadScheduledExecutor((Runnable task) -> {
      Thread thread = new Thread(task, "Adapt-Pack-Neighbors");
      thread.setDaemon(true);
      return thread;
    });
    scheduler.scheduleWithFixedDelay(this::refresh, 0L, POLL_MILLIS, TimeUnit.MILLISECONDS);
  }

  /** Hears who gains and loses the Adapt pack. */
  void follow() {
    unlistenLoaded = viewers.onLoaded(this::gained);
    unlistenLost = viewers.onLost(this::lost);
  }

  public synchronized void stop() {
    if (scheduler == null) {
      return;
    }
    scheduler.shutdownNow();
    scheduler = null;
    unlistenLoaded.run();
    unlistenLost.run();
    holders.clear();
    loaded.clear();
  }

  /** The Adapt pack players get now, or null for none; the bridge follows it at the next look, asked for at once. */
  public void pack(PackArtifact next) {
    pack = next;
    ScheduledExecutorService running;
    synchronized (this) {
      running = scheduler;
    }
    if (running != null) {
      running.execute(this::refresh);
    }
  }

  public synchronized void quit(UUID playerId) {
    loaded.remove(playerId);
    holders.remove(playerId);
  }

  /** One client report, for any pack. */
  public synchronized void status(UUID playerId, UUID packId, PackState state) {
    Holder holder = holders.get(playerId);
    if (holder == null) {
      return;
    }
    if (holder.packId.equals(packId)) {
      switch (state) {
        case LOADED -> {
          holder.loaded = true;
          proven = true;
        }
        case DOWNLOAD_FAILED, FAILED -> {
          holders.remove(playerId);
          refuse();
        }
        case DECLINED -> holders.remove(playerId);
        case DISCARDED -> {
          if (holder.replacing) {
            holder.replacing = false;
          } else {
            holders.remove(playerId);
          }
        }
        default -> {
        }
      }
      return;
    }
    PackArtifact main = pack;
    if (state == PackState.LOADED && holder.loaded && (main == null || !main.id().equals(packId))) {
      restore(playerId, holder);
    }
  }

  /** Looks at the Adapt pack and the neighbour packs once and rebuilds the bridge when either changed. */
  void refresh() {
    synchronized (building) {
      try {
        PackArtifact main = pack;
        List<NeighborPacks.Candidate> found = main == null ? List.of() : neighbors.find();
        if (Objects.equals(main, builtFor) && found.equals(seen)) {
          return;
        }
        BridgePack.Built built;
        if (main == null) {
          built = new BridgePack.Built(null, List.of(), List.of(), List.of());
        } else {
          if (!main.equals(ownFor)) {
            own = BridgePack.own(main);
            ownFor = main;
          }
          built = BridgePack.build(own, NeighborPacks.read(found));
        }
        builtFor = main;
        seen = found;
        unjoined(built);
        publish(built);
      } catch (IOException | RuntimeException failure) {
        AdaptLog.warn("Could not join Adapt's item art with another pack's: " + failure);
      }
    }
  }

  private void publish(BridgePack.Built built) {
    PackArtifact next = built.artifact();
    PackArtifact previous;
    synchronized (this) {
      previous = bridge;
    }
    if (Objects.equals(next, previous)) {
      return;
    }
    Hosted where = next == null ? null : host.publish(next);
    if (next == null) {
      host.withdraw();
    }
    report(built, where);
    synchronized (this) {
      for (Map.Entry<UUID, Holder> holder : holders.entrySet()) {
        link.remove(holder.getKey(), holder.getValue().packId);
      }
      holders.clear();
      bridge = next;
      hosted = where;
      proven = false;
      refused = false;
      for (UUID playerId : List.copyOf(loaded)) {
        offer(playerId);
      }
    }
  }

  private static void report(BridgePack.Built built, Hosted where) {
    if (built.artifact() == null) {
      AdaptLog.info("No other pack replaces a file the Adapt pack replaces any more; the bridge pack is withdrawn.");
      return;
    }
    if (!built.shaders().isEmpty()) {
      AdaptLog.info("The Adapt pack and " + String.join(", ", built.shaders()) + "'s both replace the text shader; "
          + (where == null ? "nothing can serve the bridge pack that joins them, so set pack.hud to hotbar if text or "
          + "the HUD draws wrong." : "players who load the Adapt pack get a bridge pack on top with both."));
    }
    if (built.shared().isEmpty()) {
      return;
    }
    Map<String, Set<String>> byNeighbor = new TreeMap<>();
    Set<String> overlapping = new TreeSet<>();
    for (BridgePack.Shared shared : built.shared()) {
      byNeighbor.computeIfAbsent(shared.neighbor(), (String ignored) -> new TreeSet<>()).add(shared.item());
      if (shared.numbersOverlap()) {
        overlapping.add(shared.item());
      }
    }
    List<String> parts = new ArrayList<>();
    for (Map.Entry<String, Set<String>> neighbor : byNeighbor.entrySet()) {
      parts.add(neighbor.getKey() + " (" + String.join(", ", neighbor.getValue()) + ")");
    }
    String shared = String.join("; ", parts);
    if (where == null) {
      AdaptLog.warn("Adapt's item art shares items with " + shared + ", and nothing can serve the bridge pack that "
          + "draws both: pack.serve is off or pack.externalUrl is set. The pack loaded last wins on those items.");
    } else {
      AdaptLog.info("Adapt's item art shares items with " + shared + "; players who load the Adapt pack get a bridge "
          + "pack on top that draws both.");
    }
    if (!overlapping.isEmpty()) {
      AdaptLog.warn("Another pack uses custom model data numbers Adapt uses on " + String.join(", ", overlapping)
          + "; Adapt's art wins on those numbers.");
    }
  }

  private void unjoined(BridgePack.Built built) {
    for (String neighbor : built.unjoined()) {
      if (shaderWarned.add(neighbor)) {
        AdaptLog.warn(neighbor + "'s pack replaces the text shader Adapt's corner HUD replaces too, and Adapt could "
            + "not join the two. If text or the HUD draws wrong, set pack.hud to hotbar.");
      }
    }
  }

  private synchronized void gained(UUID playerId) {
    loaded.add(playerId);
    offer(playerId);
  }

  private synchronized void lost(UUID playerId) {
    loaded.remove(playerId);
    Holder holder = holders.remove(playerId);
    if (holder != null) {
      link.remove(playerId, holder.packId);
    }
  }

  /** Sends the bridge to a player who loaded the Adapt pack, can reach the bridge and does not hold it. */
  private void offer(UUID playerId) {
    if (bridge == null || hosted == null || refused || holders.containsKey(playerId) || !link.available()
        || hosted.privateOnly() && !PrivateNetworks.contains(link.address(playerId))) {
      return;
    }
    holders.put(playerId, new Holder(bridge.id()));
    link.offer(playerId, new PackOffer(bridge.id(), hosted.url(), bridge.sha1Hex(), "", false));
  }

  /** Puts the bridge back on top after another pack loaded over it, unless that was done lately. */
  private void restore(UUID playerId, Holder holder) {
    long now = clock.getAsLong();
    if (holder.restored != Long.MIN_VALUE && now - holder.restored < RESTORE_MILLIS) {
      return;
    }
    holder.restored = now;
    holder.loaded = false;
    holder.replacing = true;
    link.remove(playerId, holder.packId);
    link.offer(playerId, new PackOffer(holder.packId, hosted.url(), bridge.sha1Hex(), "", false));
  }

  /** A failed load before any player ever loaded this bridge means players cannot get it: stop offering it. */
  private void refuse() {
    if (proven || refused) {
      return;
    }
    refused = true;
    for (Map.Entry<UUID, Holder> holder : holders.entrySet()) {
      link.remove(holder.getKey(), holder.getValue().packId);
    }
    holders.clear();
    AdaptLog.warn("A player could not load Adapt's bridge pack from " + hosted.url() + ", so it is no longer offered "
        + "and the pack loaded last wins on files Adapt shares with another pack. Set pack.publicUrl to an address "
        + "players reach.");
  }

  private static final class Holder {
    private final UUID packId;
    private boolean loaded;
    /** True from taking the bridge off a client to put it back on top until the client reports it discarded. */
    private boolean replacing;
    private long restored = Long.MIN_VALUE;

    private Holder(UUID packId) {
      this.packId = packId;
    }
  }
}
