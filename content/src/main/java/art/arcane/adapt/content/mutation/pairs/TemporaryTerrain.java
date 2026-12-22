package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.TemporaryBlockJournal;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockFromToEvent;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import art.arcane.adapt.platform.event.player.PlayerBucketFillEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Blocks an ability places, digs out or floods for a while, then puts back exactly as they were. Every cell is
 * journaled in its chunk's data before it changes, so a crash restores it on the next chunk load; while live it is held
 * through {@link TemporaryBlocks}, so nothing can mine, push or blow it up for drops. One instance per ability, built
 * once with a journal key that never changes.
 */
public final class TemporaryTerrain {
  private static final Set<TemporaryTerrain> LIVE = ConcurrentHashMap.newKeySet();
  private static final Id AIR = Id.minecraft("air");
  private static final Id WATER = Id.minecraft("water");
  private static final Id LAVA = Id.minecraft("lava");
  private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};
  private static final int MAX_LIFT = 8;
  private static final int IGNITE_REACH = 3;

  private final PairAbility<?> owner;
  private final TemporaryBlockJournal journal;
  private final DataKey<List<String>> statesKey;
  private final Map<Spot, Cell> cells = new ConcurrentHashMap<>();
  private final Map<UUID, Set<Lease>> leases = new ConcurrentHashMap<>();

  public record BlockChange(BlockRef block, BlockStateRef state) {
  }

  /**
   * How cells are chosen. {@code playerGap} keeps cells that far from any other player open; {@code broken} hears a
   * player breaking a placed cell.
   */
  public record Rules(boolean allOrNothing, boolean replaceableOnly, int playerGap, boolean skipEntityCells,
                      boolean refusePlaced, @Nullable Consumer<BlockRef> broken) {
    public static Rules standard() {
      return new Rules(false, true, 1, true, true, null);
    }
  }

  /** Keep {@code journalKey} stable forever: it names the chunk data a crash recovers from. */
  public TemporaryTerrain(PairAbility<?> owner, String journalKey) {
    this.owner = owner;
    this.journal = new TemporaryBlockJournal(owner, journalKey, this::recover);
    this.statesKey = DataKey.adapt(journalKey + "_states", DataCodecs.STRING_LIST);
  }

  /**
   * Quits release the player's leases on every live instance; a break of a placed cell drops nothing and is reported;
   * chunk loads and unloads and fluid flow reach every live instance, so an owner need not forward them.
   */
  public static void register(ContentRegistrar registrar) {
    registrar.listener(new PairStateCleanup((UUID player) -> {
      for (TemporaryTerrain terrain : LIVE) {
        terrain.releaseAll(player);
      }
    }, () -> {
      for (TemporaryTerrain terrain : List.copyOf(LIVE)) {
        terrain.stop();
      }
    }));
    registrar.listener(new Guard());
  }

  public @Nullable Lease place(PlayerRef player, List<BlockChange> changes, int lifeTicks, Rules rules) {
    List<BlockChange> planned = new ArrayList<>(changes);
    return lease(player, Kind.PLACE, planned, lifeTicks, rules);
  }

  public @Nullable Lease dig(PlayerRef player, List<BlockRef> cells, int lifeTicks, Rules rules) {
    if (cells.isEmpty()) {
      return null;
    }
    BlockStateRef air = AdaptApi.platform().host().items().blockState(AIR);
    List<BlockChange> planned = new ArrayList<>(cells.size());
    for (BlockRef cell : cells) {
      planned.add(new BlockChange(cell, air));
    }
    return lease(player, Kind.DIG, planned, lifeTicks, rules);
  }

  /** Still sources of {@code fluid}; refused for water where water evaporates, and beside the opposite fluid per cell. */
  public @Nullable Lease fluid(PlayerRef player, List<BlockRef> cells, Id fluid, int lifeTicks, Rules rules) {
    if (cells.isEmpty() || (!WATER.equals(fluid) && !LAVA.equals(fluid))) {
      return null;
    }
    if (WATER.equals(fluid) && cells.get(0).world().environment() == Environment.NETHER) {
      return null;
    }
    BlockStateRef source = AdaptApi.platform().host().items().blockState(fluid);
    List<BlockChange> planned = new ArrayList<>(cells.size());
    for (BlockRef cell : cells) {
      planned.add(new BlockChange(cell, source));
    }
    return lease(player, Kind.FLUID, planned, lifeTicks, rules);
  }

  PairAbility<?> owner() {
    return owner;
  }

  public boolean owns(BlockRef block) {
    return cells.containsKey(Spot.of(block));
  }

  /** Cells the player's live leases hold now. */
  public int live(PlayerRef player) {
    Set<Lease> held = leases.get(player.uuid());
    if (held == null) {
      return 0;
    }
    int count = 0;
    for (Lease lease : held) {
      count += lease.cells.size();
    }
    return count;
  }

  public void releaseAll(UUID player) {
    Set<Lease> held = leases.remove(player);
    if (held == null) {
      return;
    }
    for (Lease lease : List.copyOf(held)) {
      lease.release();
    }
  }

  /** Call from {@code onRuntimeActivated}: replays journals left by a crash in every loaded chunk. */
  public void start() {
    LIVE.add(this);
    journal.recoverLoadedChunks();
  }

  /** Call from {@code unregister}: restores every live cell now, each on its own region. */
  public void stop() {
    LIVE.remove(this);
    journal.stop();
    for (Set<Lease> held : leases.values()) {
      for (Lease lease : held) {
        lease.live = false;
      }
    }
    leases.clear();
    for (Cell cell : List.copyOf(cells.values())) {
      onRegion(cell.block(), () -> restore(cell));
    }
  }

  /** A load replays the journal, an unload restores before the chunk saves; {@link Guard} calls it for every instance. */
  public void on(ChunkEvent e) {
    if (e.phase() == ChunkEvent.Phase.UNLOAD) {
      UUID world = e.world().uid();
      int chunkX = e.chunk().x();
      int chunkZ = e.chunk().z();
      for (Map.Entry<Spot, Cell> entry : cells.entrySet()) {
        Spot spot = entry.getKey();
        if (spot.world().equals(world) && (spot.x() >> 4) == chunkX && (spot.z() >> 4) == chunkZ) {
          restore(entry.getValue());
        }
      }
      return;
    }
    journal.on(e);
  }

  /** Fluid cells never flow, and nothing flows into a dug cell; {@link Guard} calls it for every instance. */
  public void on(BlockFromToEvent e) {
    Cell from = cells.get(Spot.of(e.block()));
    Cell into = cells.get(Spot.of(e.toBlock()));
    if ((from != null && from.lease().kind == Kind.FLUID) || (into != null && into.lease().kind == Kind.DIG)) {
      e.setCancelled(true);
    }
  }

  private boolean fluidAt(BlockRef block) {
    Cell cell = cells.get(Spot.of(block));
    return cell != null && cell.lease().kind == Kind.FLUID;
  }

  private boolean lavaNear(BlockRef block) {
    if (cells.isEmpty()) {
      return false;
    }
    UUID world = block.world().uid();
    for (int dx = -IGNITE_REACH; dx <= IGNITE_REACH; dx++) {
      for (int dy = -IGNITE_REACH; dy <= 1; dy++) {
        for (int dz = -IGNITE_REACH; dz <= IGNITE_REACH; dz++) {
          Cell cell = cells.get(new Spot(world, block.x() + dx, block.y() + dy, block.z() + dz));
          if (cell != null && cell.lease().kind == Kind.FLUID && LAVA.equals(cell.placed())) {
            return true;
          }
        }
      }
    }
    return false;
  }

  private @Nullable Lease lease(PlayerRef player, Kind kind, List<BlockChange> planned, int lifeTicks, Rules rules) {
    if (planned.isEmpty()) {
      return null;
    }
    AdaptScheduler scheduler = AdaptApi.scheduler();
    Lease lease = new Lease(player.uuid(), kind, rules.broken());
    Set<Spot> seen = ConcurrentHashMap.newKeySet();
    List<BlockChange> passed = new ArrayList<>();
    List<BlockChange> foreign = new ArrayList<>();
    for (BlockChange change : planned) {
      if (!seen.add(Spot.of(change.block()))) {
        continue;
      }
      if (!scheduler.owns(change.block().location())) {
        foreign.add(change);
      } else if (allowed(player, kind, change.block(), change.state(), rules)) {
        passed.add(change);
      } else if (rules.allOrNothing()) {
        return null;
      }
    }
    if (passed.isEmpty() && foreign.isEmpty()) {
      return null;
    }
    for (BlockChange change : passed) {
      apply(lease, change);
    }
    for (BlockChange change : foreign) {
      scheduler.runAt(change.block().location(), () -> {
        if (lease.live && allowed(player, kind, change.block(), change.state(), rules)) {
          apply(lease, change);
        }
      });
    }
    if (lease.cells.isEmpty() && foreign.isEmpty()) {
      return null;
    }
    LIVE.add(this);
    leases.computeIfAbsent(player.uuid(), (UUID ignored) -> ConcurrentHashMap.newKeySet()).add(lease);
    lease.anchor = planned.get(0).block().location();
    lease.schedule(Math.max(1, lifeTicks));
    return lease;
  }

  private boolean allowed(PlayerRef player, Kind kind, BlockRef block, BlockStateRef state, Rules rules) {
    WorldRef world = block.world();
    if (block.y() < world.minHeight() || block.y() >= world.maxHeight() || TemporaryBlocks.isHeld(block)
        || cells.containsKey(Spot.of(block)) || !world.isInsideBorder(block.center().position())
        || keeps(block) || fragile(block)) {
      return false;
    }
    if (rules.refusePlaced() && XpProvenance.isPlayerPlaced(block)) {
      return false;
    }
    Loc at = block.location();
    if (kind == Kind.DIG) {
      if (block.isAir() || block.isLiquid() || block.hardness() < 0F
          || !owner.allows(ProtectionCheck.BLOCK_BREAK, player, at, null)) {
        return false;
      }
    } else {
      boolean open = block.isAir() || block.isReplaceable();
      if (kind == Kind.FLUID && (block.isLiquid() || !open || besideOpposite(block, state.type()))) {
        return false;
      }
      if ((rules.replaceableOnly() && !open) || !owner.allows(ProtectionCheck.BLOCK_PLACE, player, at, null)
          || (!open && !owner.allows(ProtectionCheck.BLOCK_BREAK, player, at, null))) {
        return false;
      }
      if (rules.skipEntityCells() && occupied(block)) {
        return false;
      }
    }
    return rules.playerGap() <= 0 || !nearOtherPlayer(player, block, rules.playerGap());
  }

  private void apply(Lease lease, BlockChange change) {
    BlockRef block = change.block();
    if (!lease.live || !journal.journal(block)) {
      return;
    }
    BlockStateRef original = block.state();
    Id placed = change.state().type();
    remember(block, original, placed);
    if (lease.kind == Kind.DIG) {
      block.setType(AIR, false);
    } else {
      block.setState(change.state(), false);
    }
    TemporaryBlocks.hold(block);
    cells.put(Spot.of(block), new Cell(lease, block, original, placed));
    lease.cells.add(block);
  }

  /** Puts the original back when the cell still holds what the lease put there; runs on the cell's region. */
  private void restore(Cell cell) {
    BlockRef block = cell.block();
    if (!cells.remove(Spot.of(block), cell)) {
      return;
    }
    cell.lease().cells.remove(block);
    TemporaryBlocks.release(block);
    WorldRef world = block.world();
    if (!world.isChunkLoaded(block.x() >> 4, block.z() >> 4)) {
      return;
    }
    if (block.type().equals(cell.placed())) {
      if (cell.original().isSolid()) {
        liftOut(block);
      }
      block.setState(cell.original(), false);
    }
    journal.unjournal(block);
    forget(block);
  }

  /** A cell left by a crash: its original goes back when it still holds what was placed. */
  private void recover(BlockRef block, int tag) {
    if (cells.containsKey(Spot.of(block))) {
      return;
    }
    TemporaryBlocks.release(block);
    String entry = forget(block);
    if (entry == null) {
      return;
    }
    int split = entry.lastIndexOf('|');
    if (split < 0) {
      return;
    }
    Id placed = Id.tryParse(entry.substring(split + 1));
    BlockStateRef original = decode(entry.substring(0, split));
    if (placed != null && original != null && block.type().equals(placed)) {
      if (original.isSolid()) {
        liftOut(block);
      }
      block.setState(original, false);
    }
  }

  private void broken(BlockRef block) {
    Cell cell = cells.remove(Spot.of(block));
    if (cell == null) {
      return;
    }
    cell.lease().cells.remove(block);
    TemporaryBlocks.release(block);
    journal.unjournal(block);
    forget(block);
    BlockStateRef original = cell.original();
    if (!original.isAir()) {
      AdaptApi.scheduler().runAt(block.location(), () -> {
        if (block.isAir()) {
          block.setState(original, false);
        }
      }, 1);
    }
    Consumer<BlockRef> listener = cell.lease().broken;
    if (listener != null) {
      listener.accept(block);
    }
  }

  private void remember(BlockRef block, BlockStateRef original, Id placed) {
    DataHolder data = block.world().chunkData(block.x() >> 4, block.z() >> 4);
    if (data == null) {
      return;
    }
    String prefix = position(block);
    List<String> entries = new ArrayList<>();
    List<String> existing = data.get(statesKey);
    if (existing != null) {
      for (String entry : existing) {
        if (!entry.startsWith(prefix)) {
          entries.add(entry);
        }
      }
    }
    entries.add(prefix + encode(original) + "|" + placed);
    data.set(statesKey, entries);
  }

  /** Drops the cell's stored state and returns it (the part after the position), or null when none was kept. */
  private @Nullable String forget(BlockRef block) {
    DataHolder data = block.world().chunkData(block.x() >> 4, block.z() >> 4);
    if (data == null) {
      return null;
    }
    List<String> existing = data.get(statesKey);
    if (existing == null) {
      return null;
    }
    String prefix = position(block);
    String found = null;
    List<String> kept = new ArrayList<>(existing.size());
    for (String entry : existing) {
      if (entry.startsWith(prefix)) {
        found = entry.substring(prefix.length());
      } else {
        kept.add(entry);
      }
    }
    if (kept.isEmpty()) {
      data.remove(statesKey);
    } else if (found != null) {
      data.set(statesKey, kept);
    }
    return found;
  }

  private static String position(BlockRef block) {
    return block.x() + "," + block.y() + "," + block.z() + "=";
  }

  static String encode(BlockStateRef state) {
    Map<String, String> properties = new TreeMap<>(state.properties());
    if (properties.isEmpty()) {
      return state.type().toString();
    }
    StringBuilder text = new StringBuilder(state.type().toString()).append('[');
    boolean first = true;
    for (Map.Entry<String, String> property : properties.entrySet()) {
      if (!first) {
        text.append(',');
      }
      text.append(property.getKey()).append('=').append(property.getValue());
      first = false;
    }
    return text.append(']').toString();
  }

  static @Nullable BlockStateRef decode(String text) {
    int open = text.indexOf('[');
    Id type = Id.tryParse(open < 0 ? text : text.substring(0, open));
    if (type == null) {
      return null;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(type);
    if (state == null || open < 0 || !text.endsWith("]")) {
      return state;
    }
    for (String property : text.substring(open + 1, text.length() - 1).split(",")) {
      int equals = property.indexOf('=');
      if (equals <= 0) {
        continue;
      }
      try {
        state = state.with(property.substring(0, equals), property.substring(equals + 1));
      } catch (IllegalArgumentException unknown) {
        AdaptApi.log().verbose("Temporary terrain skipped an unknown block property " + property);
      }
    }
    return state;
  }

  /** Living entities standing in a cell that becomes solid again move up to the first two open cells above. */
  private static void liftOut(BlockRef block) {
    Box cell = new Box(block.x(), block.y(), block.z(), block.x() + 1D, block.y() + 1D, block.z() + 1D);
    WorldRef world = block.world();
    for (EntityRef entity : world.entitiesIn(cell.expand(2D), (EntityRef found) -> found instanceof LivingRef)) {
      if (!entity.boundingBox().overlaps(cell)) {
        continue;
      }
      Loc at = entity.location();
      for (int up = 1; up <= MAX_LIFT; up++) {
        int y = block.y() + up;
        if (y + 1 >= world.maxHeight()) {
          break;
        }
        if (world.blockAt(at.blockX(), y, at.blockZ()).isPassable()
            && world.blockAt(at.blockX(), y + 1, at.blockZ()).isPassable()) {
          entity.teleport(new Loc(world, at.x(), y, at.z(), at.yaw(), at.pitch()), TeleportCause.PLUGIN);
          break;
        }
      }
    }
  }

  private static boolean occupied(BlockRef block) {
    Box cell = new Box(block.x(), block.y(), block.z(), block.x() + 1D, block.y() + 1D, block.z() + 1D);
    for (EntityRef entity : block.world().entitiesIn(cell.expand(2D),
        (EntityRef found) -> found instanceof LivingRef && !found.has(EntityTrait.DISPLAY))) {
      if (entity.boundingBox().overlaps(cell)) {
        return true;
      }
    }
    return false;
  }

  private static boolean nearOtherPlayer(PlayerRef player, BlockRef block, int gap) {
    for (PlayerRef other : block.world().players()) {
      if (other.uuid().equals(player.uuid())) {
        continue;
      }
      Loc at = other.location();
      if (Math.abs(at.blockX() - block.x()) <= gap && Math.abs(at.blockZ() - block.z()) <= gap
          && block.y() >= at.blockY() - gap && block.y() <= at.blockY() + 1 + gap) {
        return true;
      }
    }
    return false;
  }

  private static boolean besideOpposite(BlockRef block, Id fluid) {
    Id opposite = WATER.equals(fluid) ? LAVA : WATER;
    for (BlockFace face : SIDES) {
      if (block.relative(face).type().equals(opposite)) {
        return true;
      }
    }
    return false;
  }

  /** Block entities, containers and anything holding data a plain state would lose. */
  private static boolean keeps(BlockRef block) {
    return block.blockEntityData() != null || block.hasData() || block.container() != null
        || block.blockInventory() != null || block.campfire().isPresent();
  }

  /** Suspicious blocks, beds and doors: halves or loot that a restore cannot rebuild. */
  private static boolean fragile(BlockRef block) {
    String path = block.type().path();
    return path.startsWith("suspicious_") || path.endsWith("_bed") || path.endsWith("_door");
  }

  private static void onRegion(BlockRef block, Runnable task) {
    if (AdaptApi.scheduler().owns(block.location())) {
      task.run();
    } else {
      AdaptApi.scheduler().runAt(block.location(), task);
    }
  }

  private enum Kind {
    PLACE,
    DIG,
    FLUID
  }

  /** One leased set of cells; restored on expiry, {@link #release}, quit, unload, stop or crash recovery. */
  public final class Lease {
    private final UUID player;
    private final Kind kind;
    private final @Nullable Consumer<BlockRef> broken;
    private final List<BlockRef> cells = new CopyOnWriteArrayList<>();
    private final AtomicInteger extra = new AtomicInteger();
    private volatile boolean live = true;
    private @Nullable Loc anchor;

    private Lease(UUID player, Kind kind, @Nullable Consumer<BlockRef> broken) {
      this.player = player;
      this.kind = kind;
      this.broken = broken;
    }

    /** The cells this lease holds now. */
    public List<BlockRef> cells() {
      return List.copyOf(cells);
    }

    /** True only while this lease still holds the exact cell and its placed material. */
    public boolean holds(BlockRef block) {
      Cell cell = TemporaryTerrain.this.cells.get(Spot.of(block));
      return live && cell != null && cell.lease() == this && cell.placed().equals(block.type());
    }

    public boolean live() {
      return live;
    }

    /** Adds {@code ticks} to the time left. */
    public void extend(int ticks) {
      if (ticks > 0 && live) {
        extra.addAndGet(ticks);
      }
    }

    /** Restores every cell now. */
    public void release() {
      if (!live) {
        return;
      }
      live = false;
      Set<Lease> held = leases.get(player);
      if (held != null) {
        held.remove(this);
        if (held.isEmpty()) {
          leases.remove(player, held);
        }
      }
      for (BlockRef block : List.copyOf(cells)) {
        Cell cell = TemporaryTerrain.this.cells.get(Spot.of(block));
        if (cell != null && cell.lease() == this) {
          onRegion(block, () -> restore(cell));
        }
      }
    }

    private void schedule(int ticks) {
      Loc at = anchor;
      if (at == null || !AdaptApi.scheduler().runAt(at, this::expire, ticks)) {
        release();
      }
    }

    private void expire() {
      if (!live) {
        return;
      }
      int more = extra.getAndSet(0);
      if (more > 0) {
        schedule(more);
        return;
      }
      release();
    }
  }

  private record Cell(Lease lease, BlockRef block, BlockStateRef original, Id placed) {
  }

  private record Spot(UUID world, int x, int y, int z) {
    private static Spot of(BlockRef block) {
      return new Spot(block.world().uid(), block.x(), block.y(), block.z());
    }
  }

  /**
   * Breaks of placed cells (the global guard already stripped the drops), chunk loads and unloads, fluid flow, buckets
   * and lava fire, for every live instance.
   */
  public static final class Guard {
    @Handle(priority = EventPriority.MONITOR)
    public void on(BlockBreakEvent e) {
      for (TemporaryTerrain terrain : LIVE) {
        terrain.broken(e.block());
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(ChunkEvent e) {
      for (TemporaryTerrain terrain : LIVE) {
        terrain.on(e);
      }
    }

    @Handle(priority = EventPriority.HIGH)
    public void on(BlockFromToEvent e) {
      for (TemporaryTerrain terrain : LIVE) {
        terrain.on(e);
      }
    }

    /** A leased fluid source is never bucketed: it would hand out a free bucket of it. */
    @Handle(priority = EventPriority.HIGH)
    public void on(PlayerBucketFillEvent e) {
      for (TemporaryTerrain terrain : LIVE) {
        if (terrain.fluidAt(e.block())) {
          e.setCancelled(true);
          return;
        }
      }
    }

    /** Leased lava sets nothing alight. */
    @Handle(priority = EventPriority.HIGH)
    public void on(BlockIgniteEvent e) {
      if (e.cause() != BlockIgniteEvent.Cause.LAVA) {
        return;
      }
      for (TemporaryTerrain terrain : LIVE) {
        if (terrain.lavaNear(e.block())) {
          e.setCancelled(true);
          return;
        }
      }
    }
  }
}
