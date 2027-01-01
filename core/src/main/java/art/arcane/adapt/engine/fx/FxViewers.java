package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

public final class FxViewers {
  public static final double DEFAULT_CULL_RADIUS = 24.0D;
  public static final double MAX_CULL_RADIUS = 48.0D;
  private static final int UNINDEXED_VIEWER_INDEX = -1;
  private static final int CELL_SHIFT = 5;
  private static final long SNAPSHOT_REFRESH_TICKS = 5L;
  private static final Snapshot EMPTY = new Snapshot(Long.MIN_VALUE, new PlayerRef[0], new double[0], new double[0], new double[0], Map.of(), Map.of(), null);
  private static final Object BUILD_LOCK = new Object();
  private static final AtomicLong TICK_STAMP = new AtomicLong();
  private static volatile Snapshot snapshot = EMPTY;

  private FxViewers() {
  }

  public static void dispatch(Collection<PlayerRef> viewers, Consumer<PlayerRef> action) {
    if (viewers == null || action == null) {
      return;
    }
    FxDispatch.Emission emission = FxDispatch.emission(action::accept, null);
    Snapshot current = current();
    for (PlayerRef viewer : viewers) {
      if (viewer != null && !current.dispatch(viewer, emission) && current.shouldFallback(viewer)) {
        FxDispatch.dispatch(viewer, emission);
      }
    }
  }

  public static void dispatch(WorldRef world, double x, double y, double z, double radius, Consumer<PlayerRef> action) {
    if (action == null) {
      return;
    }
    current().dispatch(world, x, y, z, radius, FxDispatch.emission(action::accept, null));
  }

  static boolean dispatch(PlayerRef viewer, FxDispatch.Emission emission) {
    return current().dispatch(viewer, emission);
  }

  static boolean shouldFallback(PlayerRef viewer) {
    return current().shouldFallback(viewer);
  }

  static void bumpTick() {
    TICK_STAMP.incrementAndGet();
  }

  static void reset() {
    TICK_STAMP.set(0L);
    snapshot = EMPTY;
  }

  /** Marks the viewer list, so the next effect reads every player's position again. What they saw and heard still counts. */
  public static void stale() {
    // Under the lock, or a list built from the old positions could still be stored after this.
    synchronized (BUILD_LOCK) {
      if (snapshot != EMPTY) {
        snapshot.moved = true;
      }
    }
  }

  static Snapshot current() {
    long stamp = TICK_STAMP.get();
    Snapshot current = snapshot;
    if (isFresh(current, stamp)) {
      return current;
    }

    synchronized (BUILD_LOCK) {
      current = snapshot;
      stamp = TICK_STAMP.get();
      if (isFresh(current, stamp)) {
        return current;
      }

      Snapshot built = inWindow(current, stamp) ? build(current.stamp, current) : build(stamp, null);
      snapshot = built;
      return built;
    }
  }

  private static boolean isFresh(Snapshot current, long stamp) {
    return !current.moved && inWindow(current, stamp);
  }

  private static boolean inWindow(Snapshot current, long stamp) {
    return current.stamp != Long.MIN_VALUE
        && stamp >= current.stamp
        && stamp - current.stamp < SNAPSHOT_REFRESH_TICKS;
  }

  /** The viewers now. One built again within {@code open}'s window takes over its stamp and what its viewers used up. */
  private static Snapshot build(long stamp, Snapshot open) {
    AdaptCore core = AdaptCore.current();
    AdaptServer server = core == null ? null : core.getAdaptServer();
    if (server == null) {
      return emptySnapshot(stamp);
    }

    List<AdaptPlayer> adaptPlayers = server.getOnlineAdaptPlayerSnapshot();
    int capacity = adaptPlayers.size();
    PlayerRef[] players = new PlayerRef[capacity];
    double[] xs = new double[capacity];
    double[] ys = new double[capacity];
    double[] zs = new double[capacity];
    Map<UUID, Map<Long, int[]>> cells = new HashMap<>(4);
    Map<UUID, Integer> dispatchIndices = new HashMap<>(capacity);
    int count = 0;

    for (int i = 0; i < adaptPlayers.size() && count < capacity; i++) {
      AdaptPlayer adaptPlayer = adaptPlayers.get(i);
      if (adaptPlayer == null || adaptPlayer.getData() == null || adaptPlayer.getPlayer() == null) {
        continue;
      }
      PlayerRef player = adaptPlayer.getPlayer();
      int playerIndex = count;
      count = index(adaptPlayer, players, xs, ys, zs, cells, count);
      dispatchIndices.put(player.uuid(), count > playerIndex ? playerIndex : UNINDEXED_VIEWER_INDEX);
    }

    if (count < capacity) {
      players = Arrays.copyOf(players, count);
      xs = Arrays.copyOf(xs, count);
      ys = Arrays.copyOf(ys, count);
      zs = Arrays.copyOf(zs, count);
    }

    return new Snapshot(stamp, players, xs, ys, zs, cells, dispatchIndices, open);
  }

  private static Snapshot emptySnapshot(long stamp) {
    return new Snapshot(stamp, new PlayerRef[0], new double[0], new double[0], new double[0], Map.of(), Map.of(), null);
  }

  private static int index(AdaptPlayer adaptPlayer, PlayerRef[] players, double[] xs, double[] ys, double[] zs,
                           Map<UUID, Map<Long, int[]>> cells, int count) {
    PlayerRef player = adaptPlayer.getPlayer();
    AdaptPlayer.FxPosition position = adaptPlayer.getFxPosition();
    if (player == null || position == null || position.world() == null) {
      return count;
    }

    WorldRef world = position.world();
    players[count] = player;
    xs[count] = position.x();
    ys[count] = position.y();
    zs[count] = position.z();
    Map<Long, int[]> worldCells = cells.computeIfAbsent(world.uid(), w -> new HashMap<>(64));
    addToBucket(worldCells, cellKey(position.x(), position.z()), count);
    return count + 1;
  }

  private static void addToBucket(Map<Long, int[]> worldCells, long key, int index) {
    int[] bucket = worldCells.get(key);
    if (bucket == null) {
      bucket = new int[5];
      bucket[0] = 1;
      bucket[1] = index;
      worldCells.put(key, bucket);
      return;
    }

    int used = bucket[0];
    if (used + 1 >= bucket.length) {
      bucket = Arrays.copyOf(bucket, bucket.length * 2);
      worldCells.put(key, bucket);
    }
    bucket[used + 1] = index;
    bucket[0] = used + 1;
  }

  private static long cellKey(double x, double z) {
    int cx = ((int) Math.floor(x)) >> CELL_SHIFT;
    int cz = ((int) Math.floor(z)) >> CELL_SHIFT;
    return (((long) cx) << 32) ^ (cz & 0xFFFFFFFFL);
  }

  static final class Snapshot {
    final long stamp;
    private final PlayerRef[] players;
    private final double[] xs;
    private final double[] ys;
    private final double[] zs;
    private final Map<UUID, Map<Long, int[]>> cells;
    private final Map<UUID, Integer> dispatchIndices;
    private final AtomicReferenceArray<Load> loads;
    private volatile boolean moved;

    private Snapshot(long stamp, PlayerRef[] players, double[] xs, double[] ys, double[] zs, Map<UUID, Map<Long, int[]>> cells, Map<UUID, Integer> dispatchIndices, Snapshot open) {
      this.stamp = stamp;
      this.players = players;
      this.xs = xs;
      this.ys = ys;
      this.zs = zs;
      this.cells = cells;
      this.dispatchIndices = dispatchIndices;
      this.loads = new AtomicReferenceArray<>(players.length);
      if (open == null) {
        return;
      }
      for (int index = 0; index < players.length; index++) {
        int before = open.indexOf(players[index]);
        // A player who rejoined within the window has a new ref and starts over.
        if (before != UNINDEXED_VIEWER_INDEX && open.players[before] == players[index]) {
          loads.set(index, open.load(before));
        }
      }
    }

    /** The indices of the players within {@code radius} of a point. */
    int[] viewers(WorldRef world, double x, double y, double z, double radius) {
      Found found = new Found();
      visit(world, x, y, z, radius, found);
      return found.indices();
    }

    PlayerRef player(int index) {
      return players[index];
    }

    /** Counts one decorative emission for the viewer unless they already had {@code ceiling} of any kind this tick. */
    boolean tryEmit(int index, int ceiling) {
      return known(index) && load(index).emit((int) TICK_STAMP.get(), ceiling);
    }

    /** As {@link #tryEmit}, but only earlier gameplay emissions count, so decoration never uses up the limit. */
    boolean tryEmitGameplay(int index) {
      return known(index) && load(index).emitGameplay((int) TICK_STAMP.get());
    }

    /** Counts {@code notes} sounds played as one unless the listener already had {@code ceiling} in this window. */
    boolean tryHear(int index, int notes, int ceiling) {
      return known(index) && load(index).hear(notes, ceiling);
    }

    void dispatch(int index, FxDispatch.Emission emission) {
      if (known(index) && emission != null) {
        load(index).batch.enqueue(emission);
      }
    }

    private boolean known(int index) {
      return index >= 0 && index < players.length;
    }

    private Load load(int index) {
      Load load = loads.get(index);
      if (load != null) {
        return load;
      }
      Load created = new Load(players[index], (int) TICK_STAMP.get());
      return loads.compareAndSet(index, null, created) ? created : loads.get(index);
    }

    void dispatch(WorldRef world, double x, double y, double z, double radius, FxDispatch.Emission emission) {
      if (emission == null) {
        return;
      }
      visit(world, x, y, z, radius, index -> dispatch(index, emission));
    }

    boolean dispatch(PlayerRef viewer, FxDispatch.Emission emission) {
      Integer index = dispatchIndices.get(viewer.uuid());
      if (index == null || index < 0) {
        return false;
      }
      dispatch(index, emission);
      return true;
    }

    int indexOf(PlayerRef viewer) {
      return dispatchIndices.getOrDefault(viewer.uuid(), UNINDEXED_VIEWER_INDEX);
    }

    double distance(int index, double x, double y, double z) {
      double dx = xs[index] - x;
      double dy = ys[index] - y;
      double dz = zs[index] - z;
      return Math.sqrt((dx * dx) + (dy * dy) + (dz * dz));
    }

    boolean shouldFallback(PlayerRef viewer) {
      Integer index = dispatchIndices.get(viewer.uuid());
      return index == null || index == UNINDEXED_VIEWER_INDEX;
    }

    private void visit(WorldRef world, double x, double y, double z, double radius, IntConsumer action) {
      if (world == null || radius <= 0) {
        return;
      }

      Map<Long, int[]> worldCells = cells.get(world.uid());
      if (worldCells == null || worldCells.isEmpty()) {
        return;
      }

      double clamped = Math.min(MAX_CULL_RADIUS, radius);
      double radiusSq = clamped * clamped;
      int cxMin = ((int) Math.floor(x - clamped)) >> CELL_SHIFT;
      int cxMax = ((int) Math.floor(x + clamped)) >> CELL_SHIFT;
      int czMin = ((int) Math.floor(z - clamped)) >> CELL_SHIFT;
      int czMax = ((int) Math.floor(z + clamped)) >> CELL_SHIFT;
      for (int cx = cxMin; cx <= cxMax; cx++) {
        for (int cz = czMin; cz <= czMax; cz++) {
          int[] bucket = worldCells.get((((long) cx) << 32) ^ (cz & 0xFFFFFFFFL));
          if (bucket == null) {
            continue;
          }

          int used = bucket[0];
          for (int k = 1; k <= used; k++) {
            int index = bucket[k];
            double dx = xs[index] - x;
            double dy = ys[index] - y;
            double dz = zs[index] - z;
            if ((dx * dx) + (dy * dy) + (dz * dz) <= radiusSq) {
              action.accept(index);
            }
          }
        }
      }
    }
  }

  /** What one player used up of their budgets, and the effects queued for them. Snapshots of one window share it. */
  private static final class Load {
    private static final int HALF = 16;
    private final FxDispatch.ViewerBatch batch;
    /** The tick in the high half, then the gameplay emissions and all emissions of that tick. */
    private final AtomicLong emissions;
    private final AtomicInteger sounds = new AtomicInteger();

    private Load(PlayerRef player, int tick) {
      batch = new FxDispatch.ViewerBatch(player);
      emissions = new AtomicLong(Integer.toUnsignedLong(tick) << 32);
    }

    private boolean emit(int tick, int ceiling) {
      return count(tick, 0, 1, ceiling);
    }

    private boolean emitGameplay(int tick) {
      return count(tick, HALF, (1 << HALF) | 1, FxBudget.PER_VIEWER_EMISSION_CAP);
    }

    /** A Folia region may pass the last tick after another has counted in this one. Its emission counts in this one. */
    private boolean count(int tick, int shift, int step, int ceiling) {
      while (true) {
        long current = emissions.get();
        int counted = (int) (current >>> 32);
        // By difference, so the tick after Integer.MAX_VALUE still counts as later.
        boolean later = tick - counted > 0;
        int used = later ? 0 : (int) current;
        if (((used >>> shift) & 0xFFFF) >= ceiling) {
          return false;
        }
        long next = (Integer.toUnsignedLong(later ? tick : counted) << 32) | Integer.toUnsignedLong(used + step);
        if (emissions.compareAndSet(current, next)) {
          return true;
        }
      }
    }

    private boolean hear(int notes, int ceiling) {
      while (true) {
        int heard = sounds.get();
        if (heard >= ceiling) {
          return false;
        }
        if (sounds.compareAndSet(heard, heard + notes)) {
          return true;
        }
      }
    }
  }

  private static final class Found implements IntConsumer {
    private int[] indices = new int[16];
    private int count;

    @Override
    public void accept(int index) {
      if (count == indices.length) {
        indices = Arrays.copyOf(indices, count * 2);
      }
      indices[count++] = index;
    }

    private int[] indices() {
      return Arrays.copyOf(indices, count);
    }
  }
}
