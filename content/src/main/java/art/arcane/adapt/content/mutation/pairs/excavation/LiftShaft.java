package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectElevator;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Excavation leading Architect, second ability: sinking a Landshaper shaft with a building block in the off hand carries
 * it on through stone with the hotbar pickaxe, lines every open, fluid, sand or gravel wall with that block, and links
 * the top and the bottom as Architect Elevators. Sneak-right-click the floor of a shaft you dug with Grading Stakes to
 * finish it the same way. Only shafts the player dug are touched; a column journal in chunk data says which.
 */
public final class LiftShaft extends PairAbility<LiftShaft.Config> {
  private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST);
  private static final int MAX_FOOTPRINT = 3;
  private static final int HOTBAR = 9;
  private static final int TRACKED_COLUMNS = 32;

  private final DugColumns journal = new DugColumns(MutationStore.chunk(this, "dug", DataCodecs.LONG_ARRAY, 4096));
  private final Map<UUID, Map<Long, Run>> runs = playerState();
  private Subscription route;

  /** One column the player is digging down, as far as it has gone. */
  private static final class Run {
    private int top;
    private int bottom;
    private int count;

    private Run(int y) {
      this.top = y;
      this.bottom = y;
      this.count = 1;
    }
  }

  private record Col(int x, int z) {
  }

  /** What a lift covers: the shaft's columns, its cells from {@code bottomY} to {@code topY}, and any stone to dig first. */
  record Job(WorldRef world, List<Col> columns, int bottomY, int topY, List<BlockRef> dig) {
  }

  /** A shaft found under a clicked floor, and whether the clicker dug it. */
  private record Found(Job job, boolean owned) {
  }

  public LiftShaft(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
    requires(Landshaper.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    route = StakeClicks.add(StakeClicks.SHAFT, this::click);
  }

  @Override
  public void unregister() {
    if (route != null) {
      route.cancel();
    }
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().depthByLevel, level), 1);
    statLore(v, byLevel(getConfig().maxExistingHeightByLevel, level), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start != null) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> {
        remember(player, shaft.x(), shaft.z(), shaft.topY(), shaft.bottomY());
        if (ArchitectBuilds.placedState(player.inventory().offHand()) != null) {
          fire(player, null, start.location(), false, shaft);
        }
      });
      return;
    }
    if (!BonusBreaks.isActive(player)) {
      track(player, e.block());
    }
  }

  /** Counts a break that continues a column downward; four in a row make it a shaft this player dug. */
  private void track(PlayerRef player, BlockRef block) {
    Map<Long, Run> columns = runs.computeIfAbsent(player.uuid(), (UUID id) -> new HashMap<>());
    if (columns.size() > TRACKED_COLUMNS) {
      columns.clear();
    }
    long key = ((long) block.x() << 32) ^ (block.z() & 0xFFFFFFFFL);
    Run run = columns.get(key);
    int y = block.y();
    if (run != null && y == run.bottom - 1) {
      run.bottom = y;
      run.count++;
    } else if (run != null && y == run.top + 1) {
      run.top = y;
      run.count++;
    } else if (run == null || y > run.top || y < run.bottom) {
      columns.put(key, new Run(y));
      return;
    }
    if (run.count >= getConfig().minTrackedDepth) {
      remember(player, block.x(), block.z(), run.top, run.bottom);
    }
  }

  private void remember(PlayerRef player, int x, int z, int top, int bottom) {
    journal.record(player, player.world(), x, z, top, bottom, getConfig().journalMillis);
  }

  private boolean click(PlayerRef player, ToolUse use, @Nullable BlockRef first) {
    int level = getActiveLevel(player);
    BlockRef floor = use.block();
    if (level <= 0 || first != null || !use.rightClick() || !use.sneaking() || floor == null || use.face() != BlockFace.UP
        || ArchitectBuilds.placedState(player.inventory().offHand()) == null) {
      return false;
    }
    Found found = existing(player, floor, level);
    if (found == null) {
      return false;
    }
    if (!found.owned()) {
      HudStatus.show(player, TextFormat.RED + text(player, "not_yours"));
      return true;
    }
    fire(player, null, floor.location(), false, found.job());
    return true;
  }

  /**
   * The shaft standing on {@code floor}: the open cells above it as one footprint of at most 3 by 3, climbed while its
   * walls hold, at least {@code minShaftHeight} tall; null when it is not a shaft.
   */
  private @Nullable Found existing(PlayerRef player, BlockRef floor, int level) {
    WorldRef world = floor.world();
    BlockRef start = floor.relative(BlockFace.UP);
    if (!start.isAir() || floor.isAir() || floor.isLiquid()) {
      return null;
    }
    Set<Col> footprint = footprint(start);
    if (footprint == null) {
      return null;
    }
    int limit = byLevel(getConfig().maxExistingHeightByLevel, level);
    int top = start.y();
    while (top - start.y() + 1 < limit && top + 1 < world.maxHeight() && walled(world, footprint, top + 1)) {
      top++;
    }
    if (top - start.y() + 1 < getConfig().minShaftHeight) {
      return null;
    }
    boolean owned = true;
    for (Col col : footprint) {
      owned &= journal.at(player, world, col.x(), start.y(), col.z()) != null;
    }
    return new Found(new Job(world, List.copyOf(footprint), start.y(), top, List.of()), owned);
  }

  /** The open cells joined to {@code start} on its layer, or null when they are wider than the largest shaft. */
  private static @Nullable Set<Col> footprint(BlockRef start) {
    Set<Col> found = new LinkedHashSet<>();
    Deque<Col> queue = new ArrayDeque<>();
    Col origin = new Col(start.x(), start.z());
    found.add(origin);
    queue.add(origin);
    while (!queue.isEmpty()) {
      Col at = queue.poll();
      for (BlockFace side : SIDES) {
        Col next = new Col(at.x() + side.dx(), at.z() + side.dz());
        if (!found.contains(next) && start.world().blockAt(next.x(), start.y(), next.z()).isAir()) {
          found.add(next);
          if (found.size() > MAX_FOOTPRINT * MAX_FOOTPRINT || spread(found) > MAX_FOOTPRINT) {
            return null;
          }
          queue.add(next);
        }
      }
    }
    return found;
  }

  private static int spread(Set<Col> cols) {
    int minX = Integer.MAX_VALUE;
    int maxX = Integer.MIN_VALUE;
    int minZ = Integer.MAX_VALUE;
    int maxZ = Integer.MIN_VALUE;
    for (Col col : cols) {
      minX = Math.min(minX, col.x());
      maxX = Math.max(maxX, col.x());
      minZ = Math.min(minZ, col.z());
      maxZ = Math.max(maxZ, col.z());
    }
    return Math.max(maxX - minX, maxZ - minZ) + 1;
  }

  /** Whether the layer at {@code y} is the footprint open and nothing else beside it. */
  private static boolean walled(WorldRef world, Set<Col> footprint, int y) {
    for (Col col : footprint) {
      if (!world.blockAt(col.x(), y, col.z()).isAir()) {
        return false;
      }
      for (BlockFace side : SIDES) {
        if (!footprint.contains(new Col(col.x() + side.dx(), col.z() + side.dz()))
            && world.blockAt(col.x() + side.dx(), y, col.z() + side.dz()).isAir()) {
          return false;
        }
      }
    }
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (BuildBatches.isRunning(player)) {
      return Outcome.MISSED;
    }
    Job job = context(Job.class);
    if (job == null) {
      Burrows.Shaft shaft = context(Burrows.Shaft.class);
      if (shaft == null || shaft.depth() < 2 || !player.world().uid().equals(shaft.world())) {
        return Outcome.MISSED;
      }
      WorldRef world = player.world();
      job = new Job(world, List.of(new Col(shaft.x(), shaft.z())), shaft.bottomY(), shaft.topY(),
          deeper(player, world, shaft, use.level()));
    }
    Job lift = job;
    if (lift.dig().isEmpty()) {
      line(player, lift);
    } else {
      Config config = getConfig();
      BlockRef top = lift.world().blockAt(lift.columns().getFirst().x(), lift.topY(), lift.columns().getFirst().z());
      new SliceDig(this, player, top.center(), lift.dig(), new SliceDig.Tuning(config.sliceBlocks,
          config.durabilityPerBlock, config.pauseCheckTicks, config.maxPauseTicks, config.maxAwayBlocks),
          () -> HudStatus.show(player, TextFormat.RED + text(player, "pack_full")),
          (Boolean finished) -> {
            if (finished || lift.dig().stream().anyMatch(BlockRef::isAir)) {
              line(player, settled(lift));
            }
          }).start();
    }
    return Outcome.QUIET;
  }

  /** The stone and soil below the shaft's bottom the pickaxe and shovel take it through, down to the level's depth. */
  private List<BlockRef> deeper(PlayerRef player, WorldRef world, Burrows.Shaft shaft, int level) {
    List<BlockRef> dig = new ArrayList<>();
    if (!hasTool(player, true) && !hasTool(player, false)) {
      return dig;
    }
    int deepest = byLevel(getConfig().depthByLevel, level);
    int floor = world.minHeight() + getConfig().floorMargin;
    for (int y = shaft.bottomY() - 1; y >= floor && shaft.topY() - y + 1 <= deepest; y--) {
      BlockRef cell = world.blockAt(shaft.x(), y, shaft.z());
      BlockRef below = cell.relative(BlockFace.DOWN);
      boolean soft = ExcavationBlocks.isShovelable(cell.type());
      if (cell.isAir() || cell.isLiquid() || below.isAir() || below.isLiquid() || XpProvenance.isPlayerPlaced(cell)
          || cell.hardness() < 0F || cell.blockEntityData() != null || cell.container() != null
          || cell.type().path().startsWith("suspicious_") || !hasTool(player, soft)
          || !canBlockBreak(player, cell.location())) {
        break;
      }
      dig.add(cell);
    }
    return dig;
  }

  private static boolean hasTool(PlayerRef player, boolean shovel) {
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = inventory.item(slot);
      if (shovel ? ItemKinds.isShovel(item) : ItemKinds.isPickaxe(item)) {
        return true;
      }
    }
    return false;
  }

  /** The job with its bottom moved down to the last cell the dig opened. */
  private static Job settled(Job job) {
    Col col = job.columns().getFirst();
    int bottom = job.bottomY();
    while (bottom - 1 >= job.world().minHeight() && job.world().blockAt(col.x(), bottom - 1, col.z()).isAir()) {
      bottom--;
    }
    return new Job(job.world(), job.columns(), bottom, job.topY(), List.of());
  }

  /** Lines the walls, then links the ends, and keeps the column for the journal. */
  private void line(PlayerRef player, Job job) {
    BlockStateRef lining = ArchitectBuilds.placedState(player.inventory().offHand());
    for (Col col : job.columns()) {
      remember(player, col.x(), col.z(), job.topY(), job.bottomY());
    }
    if (lining == null) {
      return;
    }
    Set<Col> footprint = new LinkedHashSet<>(job.columns());
    ItemRef unit = player.inventory().offHand().copyWithAmount(1);
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(Math.max(1, getConfig().sliceBlocks))
        .payFrom(new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)))
        .onDone((BuildResult result) -> {
          boolean linked = link(player, job);
          HudStatus.show(player, linked ? ArchitectBuilds.report(result)
              : TextFormat.YELLOW + text(player, "no_elevator"));
        });
    for (int y = job.bottomY(); y <= job.topY(); y++) {
      for (Col col : job.columns()) {
        for (BlockFace side : SIDES) {
          if (footprint.contains(new Col(col.x() + side.dx(), col.z() + side.dz()))) {
            continue;
          }
          BlockRef wall = job.world().blockAt(col.x() + side.dx(), y, col.z() + side.dz());
          boolean loose = wall.type().isMinecraft() && List.of("sand", "red_sand", "gravel").contains(wall.type().path());
          if (loose && !XpProvenance.isPlayerPlaced(wall) && hasTool(player, true)) {
            batch.breakWithHotbar(wall, Math.max(0, getConfig().durabilityPerBlock), ItemKinds::isShovel);
            batch.place(wall, lining, unit);
          } else if (wall.isAir() || wall.isLiquid()) {
            batch.place(wall, lining, unit);
          }
        }
      }
    }
    if (BuildBatches.start(batch.build())) {
      liftFx(player, job, lining);
    } else {
      link(player, job);
    }
  }

  /** The bottom end first, so the top finds it; false when no elevator went down. */
  private boolean link(PlayerRef player, Job job) {
    ArchitectElevator elevator = ArchitectBuilds.find(ArchitectElevator.ID, ArchitectElevator.class);
    if (elevator == null) {
      return false;
    }
    Col middle = job.columns().getFirst();
    double cx = job.columns().stream().mapToInt(Col::x).average().orElse(middle.x());
    double cz = job.columns().stream().mapToInt(Col::z).average().orElse(middle.z());
    double best = Double.MAX_VALUE;
    for (Col col : job.columns()) {
      double away = Math.pow(col.x() - cx, 2) + Math.pow(col.z() - cz, 2);
      if (away < best) {
        best = away;
        middle = col;
      }
    }
    boolean bottom = elevator.placeElevator(player, job.world().blockAt(middle.x(), job.bottomY(), middle.z()));
    boolean top = elevator.placeElevator(player, job.world().blockAt(middle.x(), job.topY(), middle.z()));
    return bottom && top;
  }

  private void liftFx(PlayerRef player, Job job, BlockStateRef lining) {
    Col col = job.columns().getFirst();
    Loc top = new Loc(job.world(), col.x() + 0.5D, job.topY() + 0.5D, col.z() + 0.5D);
    ExcavationFidelity.cue(this, top, "lift_shaft", FxArgs.builder().id("block", lining.type())
            .integer("depth", job.topY() - job.bottomY() + 1)
            .vector("bottom", new Vec3(col.x() + 0.5D, job.bottomY() + 0.5D, col.z() + 0.5D)).build(),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.END_ROD, 4, 0D, 0.2D, 0D, 0.3D, 0.02D)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.7F, 0.9F));
  }

  private String text(PlayerRef player, String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key).resolve(player);
  }

  @ConfigDescription("A Landshaper shaft sunk with a block in your off hand goes on through stone, lines its walls and links its ends as an elevator.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Total depth of a sunk shaft at levels 1, 2 and 3, in blocks.", impact = "Higher values dig deeper through stone.")
    int[] depthByLevel = {16, 32, 64};
    @ConfigDoc(value = "Tallest shaft finished from its floor at levels 1, 2 and 3, in blocks.", impact = "Higher values finish taller shafts.")
    int[] maxExistingHeightByLevel = {64, 128, 256};
    @ConfigDoc(value = "Blocks kept above the world floor.", impact = "Higher values stop shafts higher above the bottom of the world.")
    int floorMargin = 16;
    @ConfigDoc(value = "Least height of a shaft finished from its floor, in blocks.", impact = "Lower values finish shorter holes.")
    int minShaftHeight = 4;
    @ConfigDoc(value = "Blocks dug in a row before a column counts as a shaft you dug.", impact = "Lower values count shorter digs.")
    int minTrackedDepth = 4;
    @ConfigDoc(value = "Milliseconds a dug column stays yours.", impact = "Higher values keep old shafts finishable longer.")
    long journalMillis = 604_800_000L;
    @ConfigDoc(value = "Tool durability each dug block costs.", impact = "Higher values wear the shovel and pickaxe faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Blocks dug per slice before the pack is checked for room.", impact = "Higher values cut faster; lower values pause sooner when the pack fills.")
    int sliceBlocks = 64;
    @ConfigDoc(value = "Ticks between pack checks while the dig waits for room.", impact = "Lower values resume sooner after you make room.")
    int pauseCheckTicks = 20;
    @ConfigDoc(value = "Ticks a dig waits for room before it gives up.", impact = "Higher values wait longer for a full pack.")
    int maxPauseTicks = 1200;
    @ConfigDoc(value = "Farthest you may walk from the shaft top while it is dug, in blocks.", impact = "Higher values let you wander farther.")
    int maxAwayBlocks = 32;
  }
}
