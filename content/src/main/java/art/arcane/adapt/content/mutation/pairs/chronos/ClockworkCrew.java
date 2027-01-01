package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Architect, third ability: wind a chalk guide with a Time in a Bottle and it fills itself with Master
 * Builder's fill, block by block from the owner's supplies, while they stay near. No fill cap and no fill rate limit;
 * stored time and the blocks themselves are the cost.
 */
public final class ClockworkCrew extends PairAbility<ClockworkCrew.Config> {
  static final Id CUE = Id.adapt("chronos/clockwork_crew");
  private static final int RESUME_TICKS = 20;
  private static final int RESUME_TRIES = 30;

  private final MutationStore.PlayerSlot<long[]> progress;
  private final MutationStore.PlayerSlot<String> block;
  private final Map<UUID, Winding> windings = new ConcurrentHashMap<>();

  public ClockworkCrew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("repeater"));
    requires(MasterBuilder.ID);
    progress = MutationStore.player(this, "winding", DataCodecs.LONG_ARRAY, 64);
    block = MutationStore.player(this, "winding_block", DataCodecs.STRING, 512);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rateByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().totalByLevel, level)), 2);
  }

  @Override
  public void unregister() {
    windings.clear();
    super.unregister();
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || clicked == null
        || !ChronoTimeBottle.isBindableItem(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    BlockRef cell = clicked.relative(e.clickedFace() == null ? BlockFace.UP : e.clickedFace());
    if (chalk == null || !(chalk.cellAt(player, clicked) || chalk.cellAt(player, cell))) {
      return;
    }
    e.setCancelled(true);
    Winding running = windings.remove(player.uuid());
    if (running != null) {
      running.stopped = true;
      running.cancelled = true;
      progress.clear(player);
      block.clear(player);
      HudStatus.show(player, ArchitectBuilds.report(BuildResult.Stop.CANCELLED, running.placed));
      return;
    }
    BlockStateRef state = ArchitectBuilds.placedState(player.inventory().offHand());
    if (state == null) {
      return;
    }
    fire(player, null, clicked.location(), false, state);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockStateRef state = context(BlockStateRef.class);
    PlayerRef player = use.player();
    Winding winding = state == null ? null : plan(player, state, 0, 0);
    if (winding == null) {
      return Outcome.MISSED;
    }
    start(player, winding);
    return Outcome.QUIET;
  }

  /** The guide's fill in the player's last Master Builder mode, or null without a guide or the upgrade. */
  private @Nullable Winding plan(PlayerRef player, BlockStateRef state, int cursor, int placed) {
    MasterBuilder builder = ArchitectBuilds.find(MasterBuilder.ID, MasterBuilder.class);
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    ChalkWandItem.WandData wand = ArchitectChalkLine.plannedWand(player);
    if (builder == null || chalk == null || wand == null || builder.getActiveLevel(player) <= 0
        || chalk.guide(player, wand).isEmpty()) {
      return null;
    }
    ArchitectChalkFill.Shape shape = builder.preference(player, MasterBuilder.SHAPE);
    if (shape == ArchitectChalkFill.Shape.DISC && builder.getActiveLevel(player) < getConfig().solidMasterBuilderLevel) {
      shape = ArchitectChalkFill.Shape.OUTLINE;
    }
    List<ChalkWandItem.Point> points = ArchitectChalkFill.fill(wand.mode(), wand.plan(), shape, getConfig().wallHeight,
        1, chalk.arcRadiusLimit());
    ItemRef unit = AdaptApi.platform().host().items().create(state.placementItem(), 1);
    return new Winding(player.world().uid(), points, wand.plan().points().hashCode(), state, unit, cursor, placed);
  }

  private void start(PlayerRef player, Winding winding) {
    windings.put(player.uuid(), winding);
    save(player, winding);
    tick(player, winding);
  }

  /**
   * One tick of the crew: while the owner is online and near, lays up to the rate's share of the guide, skipping cells
   * that are full or protected and putting off cells someone stands in; pauses on no blocks or no stored time.
   */
  private void tick(PlayerRef player, Winding winding) {
    if (winding.stopped || windings.get(player.uuid()) != winding || !player.isOnline()) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    if (!BuildBatches.isRunning(player) && present(player, winding)) {
      winding.credit += byLevel(getConfig().rateByLevel, level) / 20D;
      int budget = (int) Math.floor(winding.credit);
      if (budget > 0) {
        winding.credit -= budget;
        lay(player, winding, budget, level);
      }
    }
    if (windings.get(player.uuid()) == winding) {
      AdaptApi.scheduler().runEntity(player, () -> tick(player, winding), 1);
    }
  }

  private void lay(PlayerRef player, Winding winding, int budget, int level) {
    WorldRef world = player.world();
    int total = byLevel(getConfig().totalByLevel, level);
    List<BlockRef> cells = new ArrayList<>();
    int fromCursor = 0;
    int deferred = winding.retry.size();
    while (cells.size() < budget && winding.placed + cells.size() < total
        && (winding.cursor < winding.points.size() || deferred-- > 0)) {
      boolean fresh = winding.cursor < winding.points.size();
      ChalkWandItem.Point point = fresh ? winding.points.get(winding.cursor++) : winding.retry.pollFirst();
      if (point == null || point.y() < world.minHeight() || point.y() >= world.maxHeight()
          || !world.isChunkLoaded(point.x() >> 4, point.z() >> 4)) {
        continue;
      }
      BlockRef cell = world.blockAt(point.x(), point.y(), point.z());
      if ((!cell.isAir() && !cell.isReplaceable()) || !canBlockPlace(player, cell.location())) {
        continue;
      }
      if (occupied(cell)) {
        winding.retry.addLast(point);
        continue;
      }
      cells.add(cell);
      fromCursor += fresh ? 1 : 0;
    }
    if (cells.isEmpty()) {
      if ((winding.cursor >= winding.points.size() && winding.retry.isEmpty()) || winding.placed >= total) {
        finish(player, winding, BuildResult.Stop.DONE);
      }
      return;
    }
    if (carried(player) + 1.0E-9D < getConfig().secondsPerBlock * cells.size()) {
      giveBack(winding, cells, fromCursor, cells.size());
      pause(player, winding, BuildResult.Stop.NO_ITEMS);
      return;
    }
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(cells.size()).payFrom(new ArchitectSupplyPayment(player,
        ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)));
    for (BlockRef cell : cells) {
      batch.place(cell, winding.state, winding.unit);
    }
    int fresh = fromCursor;
    batch.onDone((BuildResult result) -> landed(player, winding, cells, fresh, result));
    if (!BuildBatches.start(batch.build())) {
      giveBack(winding, cells, fromCursor, cells.size());
    }
  }

  private void landed(PlayerRef player, Winding winding, List<BlockRef> cells, int fromCursor, BuildResult result) {
    ChronoTimeBottle.spendCarried(player, getConfig().secondsPerBlock * result.placed());
    winding.paused = false;
    for (BlockRef laid : result.blocks()) {
      XpProvenance.recordPlacement(laid, player);
      winding.placed++;
      if (winding.placed % Math.max(1, getConfig().tickEvery) == 0) {
        tickFx(player, laid);
      }
    }
    if (winding.cancelled) {
      return;
    }
    if (result.stop() != BuildResult.Stop.DONE) {
      giveBack(winding, cells, fromCursor, cells.size() - result.placed() - result.skipped());
    }
    save(player, winding);
    if (result.stop() == BuildResult.Stop.NO_ITEMS && !winding.stopped) {
      pause(player, winding, BuildResult.Stop.NO_ITEMS);
    }
  }

  /** Seconds stored in every Time in a Bottle the player carries. */
  private static double carried(PlayerRef player) {
    double total = 0D;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && ChronoTimeBottle.isBindableItem(item)) {
        total += ChronoTimeBottle.getStoredSeconds(item);
      }
    }
    return total;
  }

  /**
   * Hands back the last {@code unlaid} of {@code cells}: the first {@code fromCursor} came from the guide in order, so the
   * cursor steps back over those; the rest came from the retry queue and go back to its front.
   */
  private static void giveBack(Winding winding, List<BlockRef> cells, int fromCursor, int unlaid) {
    for (int i = cells.size() - 1; i >= Math.max(0, cells.size() - unlaid); i--) {
      if (i >= fromCursor) {
        BlockRef cell = cells.get(i);
        winding.retry.addFirst(new ChalkWandItem.Point(cell.x(), cell.y(), cell.z()));
      } else {
        winding.cursor--;
      }
    }
  }

  /** Out of blocks or stored time: the crew waits and goes on by itself once the owner restocks. */
  private void pause(PlayerRef player, Winding winding, BuildResult.Stop why) {
    if (!winding.paused) {
      winding.paused = true;
      HudStatus.show(player, ArchitectBuilds.report(why, winding.placed));
    }
    winding.credit = -Math.max(1, getConfig().restockWaitTicks) * byLevel(getConfig().rateByLevel, getActiveLevel(player)) / 20D;
  }

  private void finish(PlayerRef player, Winding winding, BuildResult.Stop stop) {
    windings.remove(player.uuid(), winding);
    progress.clear(player);
    block.clear(player);
    addStat(player, "chronos.clockwork-crew.blocks", winding.placed);
    HudStatus.show(player, ArchitectBuilds.report(stop, winding.placed));
  }

  /** A small brass gear turns over the cell just laid, with a quiet clock tick. */
  private void tickFx(PlayerRef player, BlockRef laid) {
    Loc above = laid.center().add(0D, 0.8D, 0D);
    cue(above, FxCue.of(CUE), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
        .dustRing(SkillMaterial.CHRONOS_BRASS, 0.3D, 8, 0.6F)
        .particle(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.5F), 2, 0D, -0.5D, 0D, 0.2D, 0D)
        .sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.25F, 1.4F));
    ChronosCues.packCard(this, above, player, PackLook.TIME_HAND, SkillMaterial.CHRONOS_BRASS, 0.4D, Quat.IDENTITY, 10);
  }

  private boolean present(PlayerRef player, Winding winding) {
    if (!player.world().uid().equals(winding.world) || winding.points.isEmpty()) {
      return false;
    }
    ChalkWandItem.Point next = winding.points.get(Math.min(winding.cursor, winding.points.size() - 1));
    Loc at = player.location();
    double dx = at.x() - next.x();
    double dy = at.y() - next.y();
    double dz = at.z() - next.z();
    double radius = getConfig().presenceRadius;
    return (dx * dx) + (dy * dy) + (dz * dz) <= radius * radius;
  }

  private static boolean occupied(BlockRef cell) {
    Box box = new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D);
    for (EntityRef entity : cell.world().entitiesIn(box.expand(2D),
        (EntityRef found) -> found instanceof LivingRef && !found.has(EntityTrait.DISPLAY))) {
      if (entity.boundingBox().overlaps(box)) {
        return true;
      }
    }
    return false;
  }

  private void save(PlayerRef player, Winding winding) {
    progress.set(player, new long[]{winding.cursor, winding.placed, winding.planHash,
        winding.world.getMostSignificantBits(), winding.world.getLeastSignificantBits()});
    block.set(player, winding.state.asString());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Winding winding = windings.remove(e.player().uuid());
    if (winding != null) {
      winding.stopped = true;
    }
  }

  /**
   * A winding left at logout goes on from where it stopped while the player still carries the guide. Their profile loads
   * after the join, so the crew looks again every second for a while until their levels are back.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    if (progress.get(player) != null) {
      AdaptApi.scheduler().runEntity(player, () -> resume(player, RESUME_TRIES), RESUME_TICKS);
    }
  }

  private void resume(PlayerRef player, int tries) {
    long[] saved = progress.get(player);
    String state = block.get(player);
    if (!player.isOnline() || windings.containsKey(player.uuid()) || saved == null || saved.length != 5 || state == null) {
      return;
    }
    if (getActiveLevel(player) <= 0) {
      if (tries > 1) {
        AdaptApi.scheduler().runEntity(player, () -> resume(player, tries - 1), RESUME_TICKS);
      }
      return;
    }
    BlockStateRef decoded = RestoreSite.decode(state);
    Winding winding = decoded == null ? null : plan(player, decoded, (int) saved[0], (int) saved[1]);
    if (winding == null || winding.planHash != saved[2]
        || !winding.world.equals(new UUID(saved[3], saved[4]))) {
      return;
    }
    start(player, winding);
  }

  private static final class Winding {
    private final UUID world;
    private final List<ChalkWandItem.Point> points;
    private final long planHash;
    private final BlockStateRef state;
    private final ItemRef unit;
    private final Deque<ChalkWandItem.Point> retry = new ArrayDeque<>();
    private int cursor;
    private int placed;
    private double credit;
    private boolean paused;
    private volatile boolean stopped;
    private volatile boolean cancelled;

    private Winding(UUID world, List<ChalkWandItem.Point> points, long planHash, BlockStateRef state, ItemRef unit,
                    int cursor, int placed) {
      this.world = world;
      this.points = points;
      this.planHash = planHash;
      this.state = state;
      this.unit = unit;
      this.cursor = cursor;
      this.placed = placed;
    }
  }

  @ConfigDescription("Wind a chalk guide with a Time in a Bottle and it fills itself from your supplies while you stay near.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks laid per second at levels 1, 2 and 3.", impact = "Higher values finish guides sooner.")
    int[] rateByLevel = {32, 64, 128};
    @ConfigDoc(value = "Most blocks one winding lays at levels 1, 2 and 3.", impact = "Higher values fill bigger guides per winding.")
    int[] totalByLevel = {4096, 16384, 65536};
    @ConfigDoc(value = "The crew keeps building while you are this close to the next cell, in blocks.", impact = "Higher values let you work farther away.")
    double presenceRadius = 48D;
    @ConfigDoc(value = "Stored bottle seconds each laid block costs.", impact = "Higher values drain bottles faster.")
    double secondsPerBlock = 0.05D;
    @ConfigDoc(value = "Layers a wall fill stacks.", impact = "Higher values build taller walls.")
    int wallHeight = 4;
    @ConfigDoc(value = "Master Builder level a solid fill needs; below it a solid fill lays the outline.", impact = "Lower values unlock solid windings sooner.")
    int solidMasterBuilderLevel = 2;
    @ConfigDoc(value = "A clock tick sounds every this many blocks laid.", impact = "Lower values tick more often.")
    int tickEvery = 16;
    @ConfigDoc(value = "Ticks a paused crew waits before it looks for blocks and stored time again.", impact = "Lower values resume sooner after a restock.")
    int restockWaitTicks = 40;
  }
}
