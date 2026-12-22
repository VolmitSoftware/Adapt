package art.arcane.adapt.engine.batch;

import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.engine.adaptation.BonusBlockBreaks;
import art.arcane.adapt.engine.protection.ProtectionProbes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.CampfireRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Runs build batches and undoes them. Each player runs at most one batch or undo at a time, a few steps per tick on
 * their own thread, and all of them together stay under {@code [mutations] buildBlocksPerTick}. A batch that
 * {@linkplain BuildBatch.Builder#undoable records undo} is written to the player's journal when it ends, so its undo
 * survives a restart; an undo returns exactly the item each block cost, and only for a block whose type and item
 * count are still the ones placed (a container only when empty). An undo may be kept for a while so it can be
 * {@linkplain #redo redone}: the cleared blocks go back as a batch paid again from the player's inventory.
 */
public final class BuildBatches {
  private static final Id AIR = Id.minecraft("air");
  private static final Id WATER = Id.minecraft("water");
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id WATER_BUCKET = Id.minecraft("water_bucket");
  private static final String WATERLOGGED = "waterlogged";
  private static final int HOTBAR = 9;
  private static volatile BuildBatches current = new BuildBatches();

  private final BuildBudget budget = new BuildBudget();
  private final Map<UUID, Run> running = new ConcurrentHashMap<>();
  private final Map<UUID, BuildJournal> journals = new ConcurrentHashMap<>();
  private final Map<UUID, Undone> redoable = new ConcurrentHashMap<>();

  private BuildBatches() {
  }

  public static BuildBatches get() {
    return current;
  }

  /** A fresh service for a starting runtime; the previous one's runs are cancelled and its journals saved. */
  public static BuildBatches startRuntime() {
    current.shutdown();
    current = new BuildBatches();
    return current;
  }

  /** Cancels every run; what they placed so far is journaled. */
  public void shutdown() {
    for (Run run : List.copyOf(running.values())) {
      run.end(BuildResult.Stop.CANCELLED);
    }
  }

  /**
   * A step the engine batch has no step for, run just before the batch's step {@code before} (or after the last step
   * when {@code before} is the step count).
   */
  public sealed interface Extra permits Fluid, HotbarBreak {
    int before();

    BlockRef block();
  }

  /** Drains or floods {@code block}. */
  public record Fluid(int before, BlockRef block, boolean drain) implements Extra {
  }

  /**
   * Breaks {@code block} with the first hotbar item, the main hand first, that passes {@code tool} and can pay
   * {@code durability}; drops go to the inventory. A refused block is skipped; no such tool stops the batch.
   */
  public record HotbarBreak(int before, BlockRef block, int durability, Predicate<ItemRef> tool) implements Extra {
  }

  /** Starts the batch; false when the player already runs one or the batch is empty. */
  public boolean start(BuildBatch batch) {
    return start(batch, List.of());
  }

  /** Starts the batch with {@code extras} among its steps; false when the player already runs one or it is empty. */
  public boolean start(BuildBatch batch, List<Extra> extras) {
    if (batch.steps().isEmpty() && extras.isEmpty()) {
      return false;
    }
    return begin(new BuildRun(batch, extras));
  }

  /**
   * Undoes the player's newest batch made by one of {@code owners} within {@code maxAgeMillis}, paced like a batch.
   * False when nothing can be undone or the player already runs something. {@code done} gets the counts.
   */
  public boolean undo(PlayerRef player, Collection<String> owners, long maxAgeMillis, int pace,
                      Consumer<BuildResult> done) {
    return undo(player, owners, maxAgeMillis, pace, 0L, null, done);
  }

  /** As {@link #undo(PlayerRef, Collection, long, int, Consumer)}, kept {@code redoMillis} for one {@link #redo}. */
  public boolean undo(PlayerRef player, Collection<String> owners, long maxAgeMillis, int pace, long redoMillis,
                      @Nullable BiConsumer<BlockRef, BlockStateRef> removed, Consumer<BuildResult> done) {
    if (running.containsKey(player.uuid())) {
      return false;
    }
    BuildJournal.Batch batch = journal(player.uuid()).take(owners, maxAgeMillis);
    if (batch == null) {
      return false;
    }
    Consumer<BuildResult> kept = redoMillis <= 0L ? done : (BuildResult result) -> {
      if (!result.cleared().isEmpty()) {
        redoable.put(player.uuid(), new Undone(result.cleared(), System.currentTimeMillis() + redoMillis));
      }
      done.accept(result);
    };
    return begin(new UndoRun(player, batch, Math.max(1, pace), removed, kept));
  }

  /**
   * Places back the player's kept undo when one of its blocks lies within {@code radius} of {@code near}, as a batch of
   * {@code owner} paid from the inventory. The undo is used up either way once it starts. False when none is kept,
   * it ran out, it is elsewhere, or the player already runs something.
   */
  public boolean redo(PlayerRef player, Adaptation<?> owner, BlockRef near, double radius, int pace,
                      Consumer<BuildResult> done) {
    Undone undone = redoable.get(player.uuid());
    if (undone == null || running.containsKey(player.uuid())) {
      return false;
    }
    if (undone.expiresAt() < System.currentTimeMillis()) {
      redoable.remove(player.uuid(), undone);
      return false;
    }
    if (!undone.near(near, radius)) {
      return false;
    }
    BuildBatch.Builder batch = BuildBatch.of(owner, player).pace(Math.max(1, pace)).onDone(done);
    for (BuildBatch.Place place : undone.cleared()) {
      batch.place(place.block(), place.state(), place.unit());
    }
    if (!start(batch.build())) {
      return false;
    }
    redoable.remove(player.uuid(), undone);
    return true;
  }

  public boolean isRunning(PlayerRef player) {
    return running.containsKey(player.uuid());
  }

  /** Stops the player's batch or undo; what it changed so far stays and is journaled. */
  public void cancel(PlayerRef player) {
    Run run = running.get(player.uuid());
    if (run != null) {
      run.end(BuildResult.Stop.CANCELLED);
    }
  }

  /** How many undoable batches the player's journal holds. */
  public int undoable(PlayerRef player) {
    return journal(player.uuid()).size();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    cancel(e.player());
    journals.remove(id);
    redoable.remove(id);
  }

  /**
   * The first step runs on the next tick, never inside the event that started the run: a block place event keeps the
   * held stack's count until it returns, and the game skips taking the placed block when a handler changed that count.
   */
  private boolean begin(Run run) {
    PlayerRef player = run.player;
    if (running.putIfAbsent(player.uuid(), run) != null) {
      return false;
    }
    run.task = Tasks.repeatEntity(player, run::tick, 1, 1, () -> run.end(BuildResult.Stop.CANCELLED));
    if (run.task == null) {
      run.end(BuildResult.Stop.CANCELLED);
      return false;
    }
    return true;
  }

  private BuildJournal journal(UUID player) {
    return journals.computeIfAbsent(player, BuildJournal::load);
  }

  private abstract class Run {
    final PlayerRef player;
    final int pace;
    int next;
    int placed;
    int broken;
    int undone;
    int skipped;
    final List<BlockRef> changed = new ArrayList<>();
    final List<BuildBatch.Place> cleared = new ArrayList<>();
    @Nullable TaskHandle task;
    private boolean ended;

    Run(PlayerRef player, int pace) {
      this.player = player;
      this.pace = pace;
    }

    abstract int size();

    /** Runs step {@code index}; a stop ends the run there. */
    abstract @Nullable BuildResult.Stop step(int index);

    abstract void finished(BuildResult result);

    void tick() {
      if (ended) {
        return;
      }
      if (!player.isOnline()) {
        end(BuildResult.Stop.CANCELLED);
        return;
      }
      int granted = budget.claim(Math.min(pace, size() - next));
      for (int done = 0; done < granted && next < size(); done++) {
        BuildResult.Stop stop = step(next);
        next++;
        if (stop != null) {
          end(stop);
          return;
        }
      }
      if (next >= size()) {
        end(BuildResult.Stop.DONE);
      }
    }

    synchronized void end(BuildResult.Stop stop) {
      if (ended) {
        return;
      }
      ended = true;
      if (task != null) {
        task.cancel();
      }
      running.remove(player.uuid(), this);
      finished(new BuildResult(placed, broken, undone, skipped, stop, changed, cleared));
    }
  }

  private final class BuildRun extends Run {
    private final BuildBatch batch;
    private final Adaptation<?> owner;
    private final @Nullable BuildJournal.Builder journaled;
    private final List<Object> ops;

    BuildRun(BuildBatch batch, List<Extra> fluids) {
      super(batch.player(), batch.pace());
      this.batch = batch;
      this.owner = batch.owner();
      this.journaled = batch.keep() > 0 ? new BuildJournal.Builder(owner.getId().toString()) : null;
      this.ops = merged(batch.steps(), fluids);
    }

    private static List<Object> merged(List<BuildBatch.Step> steps, List<Extra> fluids) {
      List<Object> merged = new ArrayList<>(steps.size() + fluids.size());
      int fluid = 0;
      for (int index = 0; index <= steps.size(); index++) {
        while (fluid < fluids.size() && fluids.get(fluid).before() <= index) {
          merged.add(fluids.get(fluid++));
        }
        if (index < steps.size()) {
          merged.add(steps.get(index));
        }
      }
      while (fluid < fluids.size()) {
        merged.add(fluids.get(fluid++));
      }
      return merged;
    }

    @Override
    int size() {
      return ops.size();
    }

    @Override
    @Nullable BuildResult.Stop step(int index) {
      if (placed + broken >= batch.limit()) {
        return BuildResult.Stop.LIMIT;
      }
      Object op = ops.get(index);
      BlockRef block = op instanceof Extra extra ? extra.block() : ((BuildBatch.Step) op).block();
      if (!block.world().equals(player.world())) {
        skipped++;
        return null;
      }
      if (!Tasks.isOwnedByCurrentRegion(block.location())) {
        return BuildResult.Stop.OUT_OF_REACH;
      }
      if (op instanceof Fluid fluid) {
        return fluid.drain() ? drain(block) : flood(block);
      }
      if (op instanceof HotbarBreak hit) {
        return hotbarBreak(hit);
      }
      return switch ((BuildBatch.Step) op) {
        case BuildBatch.Place place -> place(place);
        case BuildBatch.Break hit -> breakBlock(hit);
      };
    }

    /** A drained source is journaled before it goes, so an undo puts it back; a waterlogged block only dries. */
    private @Nullable BuildResult.Stop drain(BlockRef block) {
      BlockStateRef state = block.state();
      boolean logged = "true".equals(state.property(WATERLOGGED));
      if ((!logged && !block.isLiquid()) || !owner.canBlockBreak(player, block.location())
          || !ProtectionProbes.attemptBlockBreakProbe(player, block)) {
        skipped++;
        return null;
      }
      if (logged) {
        block.setState(state.with(WATERLOGGED, "false"), true);
      } else {
        if (journaled != null && source(state)) {
          journaled.add(block, null);
        }
        block.setType(AIR, true);
      }
      broken++;
      return null;
    }

    private @Nullable BuildResult.Stop flood(BlockRef block) {
      BlockStateRef state = block.state();
      boolean loggable = "false".equals(state.property(WATERLOGGED));
      boolean open = block.isAir() || (block.isReplaceable() && !block.type().equals(LAVA)
          && !(block.type().equals(WATER) && source(state)));
      if ((!loggable && !open) || block.world().environment() == Environment.NETHER) {
        skipped++;
        return null;
      }
      if (!carries(WATER_BUCKET)) {
        return BuildResult.Stop.NO_ITEMS;
      }
      if (!owner.canBlockPlace(player, block.location()) || !ProtectionProbes.attemptBlockPlaceProbe(player, block)) {
        skipped++;
        return null;
      }
      if (loggable) {
        block.setState(state.with(WATERLOGGED, "true"), true);
      } else {
        block.setType(WATER, true);
        if (journaled != null) {
          journaled.add(block, null);
        }
      }
      changed.add(block);
      placed++;
      return null;
    }

    private @Nullable BuildResult.Stop hotbarBreak(HotbarBreak step) {
      BlockRef block = step.block();
      if (block.isAir() || block.isLiquid()) {
        skipped++;
        return null;
      }
      PlayerInventoryRef inventory = player.inventory();
      int slot = hotbarSlot(inventory, step);
      if (slot < 0) {
        return BuildResult.Stop.TOOL_WORN;
      }
      ItemRef tool = inventory.item(slot);
      if (!owner.canBlockBreak(player, block.location())
          || !BonusBlockBreaks.breakBlockWith(player, block, tool, step.durability(), BonusBreaks.Drops.INVENTORY)) {
        skipped++;
        return null;
      }
      if (slot != inventory.heldSlot()) {
        inventory.setItem(slot, tool);
      }
      broken++;
      return null;
    }

    private int hotbarSlot(PlayerInventoryRef inventory, HotbarBreak step) {
      int held = inventory.heldSlot();
      for (int offset = 0; offset < HOTBAR; offset++) {
        int slot = offset == 0 ? held : (offset <= held ? offset - 1 : offset);
        ItemRef item = inventory.item(slot);
        if (item != null && !item.isEmpty() && step.tool().test(item)
            && BonusBreaks.canCharge(item, step.durability())) {
          return slot;
        }
      }
      return -1;
    }

    private boolean carries(Id item) {
      if (item.equals(player.inventory().offHand().type())) {
        return true;
      }
      for (ItemRef held : player.inventory().contents()) {
        if (held != null && !held.isEmpty() && held.type().equals(item)) {
          return true;
        }
      }
      return false;
    }

    private @Nullable BuildResult.Stop place(BuildBatch.Place step) {
      BlockRef block = step.block();
      if (!block.isAir() && !block.isReplaceable()) {
        skipped++;
        return null;
      }
      if (!owner.canBlockPlace(player, block.location()) || !ProtectionProbes.attemptBlockPlaceProbe(player, block)) {
        return BuildResult.Stop.PROTECTED;
      }
      ItemRef[] taken = new ItemRef[1];
      if (!owner.payItemCost(player, "block", step.unit(), 1, () -> {
        taken[0] = batch.payment().take(step.unit());
        return taken[0] != null;
      })) {
        return BuildResult.Stop.NO_ITEMS;
      }
      BlockStateRef replaced = block.state();
      block.setState(step.state(), true);
      if (!block.type().equals(step.state().type())
          || !ProtectionProbes.callPlace(player, block, replaced, block.relative(BlockFace.DOWN),
          taken[0] == null ? step.unit() : taken[0])) {
        block.setState(replaced, false);
        if (taken[0] != null) {
          batch.payment().giveBack(taken[0]);
        }
        return BuildResult.Stop.PROTECTED;
      }
      XpProvenance.recordPlacement(block, player);
      if (journaled != null) {
        journaled.add(block, taken[0] != null && batch.payment().refundOnUndo(taken[0]) ? taken[0] : null);
      }
      changed.add(block);
      placed++;
      return null;
    }

    private @Nullable BuildResult.Stop breakBlock(BuildBatch.Break step) {
      BlockRef block = step.block();
      if (block.isAir()) {
        skipped++;
        return null;
      }
      ItemRef held = player.inventory().mainHand();
      if (!step.tool().test(held) || !BonusBreaks.canCharge(held, step.durability())) {
        return BuildResult.Stop.TOOL_WORN;
      }
      if (!owner.canBlockBreak(player, block.location()) || !BonusBlockBreaks.breakBlock(player, block, step.durability())) {
        return BuildResult.Stop.PROTECTED;
      }
      broken++;
      return null;
    }

    @Override
    void finished(BuildResult result) {
      if (journaled != null && !journaled.isEmpty()) {
        journal(player.uuid()).record(journaled.build(), batch.keep());
      }
      batch.finish(result);
    }
  }

  private final class UndoRun extends Run {
    private final BuildJournal.Batch batch;
    private final @Nullable WorldRef world;
    private final @Nullable BiConsumer<BlockRef, BlockStateRef> removed;
    private final Consumer<BuildResult> done;

    UndoRun(PlayerRef player, BuildJournal.Batch batch, int pace, @Nullable BiConsumer<BlockRef, BlockStateRef> removed,
            Consumer<BuildResult> done) {
      super(player, pace);
      this.batch = batch;
      this.removed = removed;
      this.world = AdaptCore.platform().host().world(batch.world());
      this.done = done;
    }

    @Override
    int size() {
      return batch.size();
    }

    @Override
    @Nullable BuildResult.Stop step(int index) {
      int entry = batch.size() - 1 - index;
      if (world == null || !world.isLoaded() || !world.isChunkLoaded(batch.x(entry) >> 4, batch.z(entry) >> 4)) {
        skipped++;
        return null;
      }
      BlockRef block = world.blockAt(batch.x(entry), batch.y(entry), batch.z(entry));
      if (!Tasks.isOwnedByCurrentRegion(block.location())) {
        return BuildResult.Stop.OUT_OF_REACH;
      }
      if (block.isAir() && refills(batch.stateKey(entry))) {
        return refill(block, Id.parse(batch.stateKey(entry)));
      }
      if (!BuildJournal.stateKey(block.state()).equals(batch.stateKey(entry)) || holdsItems(block)) {
        skipped++;
        return null;
      }
      if (!ProtectionProbes.callRemove(player, block)) {
        return BuildResult.Stop.PROTECTED;
      }
      BlockStateRef state = block.state();
      block.setType(AIR, true);
      XpProvenance.recordBreak(block);
      ItemRef paid = batch.paid(entry);
      if (paid != null) {
        Payments.give(player, List.of(paid));
        cleared.add(new BuildBatch.Place(block, state, paid.copyWithAmount(1)));
      }
      changed.add(block);
      undone++;
      if (removed != null) {
        try {
          removed.accept(block, state);
        } catch (RuntimeException listener) {
          AdaptLog.warn("Undo listener failed", listener);
        }
      }
      return null;
    }

    /** A journaled fluid source now gone was drained by the batch; the undo puts the source back. */
    private boolean refills(String key) {
      return key.equals(WATER.toString()) || key.equals(LAVA.toString());
    }

    private @Nullable BuildResult.Stop refill(BlockRef block, Id fluid) {
      if (!ProtectionProbes.attemptBlockPlaceProbe(player, block)) {
        return BuildResult.Stop.PROTECTED;
      }
      block.setType(fluid, true);
      changed.add(block);
      undone++;
      return null;
    }

    /** Lecterns, jukeboxes, pots and campfires hold items outside {@link BlockRef#container()}. */
    private boolean holdsItems(BlockRef block) {
      if (holdsItems(block.container()) || holdsItems(block.blockInventory())) {
        return true;
      }
      CampfireRef campfire = block.campfire().orElse(null);
      if (campfire == null) {
        return false;
      }
      for (int slot = 0; slot < campfire.size(); slot++) {
        ItemRef item = campfire.item(slot);
        if (item != null && !item.isEmpty()) {
          return true;
        }
      }
      return false;
    }

    private boolean holdsItems(@Nullable InventoryRef inventory) {
      if (inventory == null) {
        return false;
      }
      for (ItemRef item : inventory.contents()) {
        if (item != null && !item.isEmpty()) {
          return true;
        }
      }
      return false;
    }

    @Override
    void finished(BuildResult result) {
      done.accept(result);
    }
  }

  private static boolean source(BlockStateRef state) {
    String level = state.property("level");
    return level == null || "0".equals(level);
  }

  /** An undo kept for one redo: the steps that place back what it cleared, until {@code expiresAt}. */
  private record Undone(List<BuildBatch.Place> cleared, long expiresAt) {
    boolean near(BlockRef center, double radius) {
      double limit = radius * radius;
      for (BuildBatch.Place place : cleared) {
        BlockRef block = place.block();
        if (block.world().equals(center.world())) {
          double dx = block.x() - center.x();
          double dy = block.y() - center.y();
          double dz = block.z() - center.z();
          if ((dx * dx) + (dy * dy) + (dz * dz) <= limit) {
            return true;
          }
        }
      }
      return false;
    }
  }
}
