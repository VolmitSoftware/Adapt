package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/**
 * Agility leading Architect, second ability: a sneak-right-click with a chalk wand starts a survey, the sprint records
 * the cell resting on the ground under each step, and a second sneak-right-click (or the length cap) turns the run into
 * a finished polyline chalk guide that Master Builder fills as a path, a road or a wall. A route longer than one chalk
 * guide holds is kept as stretches: once a stretch is built, the next fill loads the following one onto the wand.
 */
public final class SurveyorsRun extends PairAbility<SurveyorsRun.Config> {
  private static final Id CUE = Id.adapt("agility/surveyors_run");
  /** Control points one chalk wand stores (ChalkWandItem's cap); a longer survey is simplified to fit. */
  private static final int GUIDE_VERTICES = 32;
  private static final double FIRST_TOLERANCE = 0.5D;
  private final Map<UUID, Survey> surveys = playerState();
  private final Map<UUID, Route> routes = playerState();
  private final Map<UUID, Deque<Long>> roadFills = playerState();
  private Subscription fillHook = Subscription.NONE;

  public SurveyorsRun(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
  }

  @Override
  protected void onRuntimeActivated() {
    fillHook.cancel();
    fillHook = ArchitectChalkLine.onFill(this::intercept);
  }

  @Override
  public void unregister() {
    fillHook.cancel();
    fillHook = Subscription.NONE;
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lengthByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().roadWidthByLevel, level)), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !player.isSneaking()
        || (e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || ChalkWandItem.read(player.inventory().mainHand()) == null
        || ArchitectBuilds.placedState(player.inventory().offHand()) != null || getActiveLevel(player) <= 0) {
      return;
    }
    e.setUseItem(UseResult.DENY);
    e.setUseBlock(UseResult.DENY);
    e.setCancelled(true);
    if (surveys.containsKey(player.uuid())) {
      finish(player);
    } else {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Survey survey = surveys.get(player.uuid());
    if (survey == null || !e.changedBlock()) {
      return;
    }
    if (!e.to().world().uid().equals(survey.world)) {
      surveys.remove(player.uuid());
      return;
    }
    if (player.isSprinting() && ChalkWandItem.read(player.inventory().mainHand()) != null && record(player, survey, e.to())
        && survey.cells.size() >= survey.cap) {
      finish(player);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Survey survey = new Survey(player.world().uid(), byLevel(getConfig().lengthByLevel, use.level()));
    surveys.put(player.uuid(), survey);
    record(player, survey, player.location());
    return Outcome.INSTANT;
  }

  /** Adds the cell resting on the ground under {@code at}; false when it is the last cell again. */
  private boolean record(PlayerRef player, Survey survey, Loc at) {
    WorldRef world = at.world();
    int y = at.blockY();
    for (int depth = 1; depth <= getConfig().groundSearch; depth++) {
      if (!world.blockAt(at.blockX(), at.blockY() - depth, at.blockZ()).isPassable()) {
        y = at.blockY() - depth + 1;
        break;
      }
    }
    Point cell = new Point(at.blockX(), y, at.blockZ());
    if (!survey.cells.isEmpty() && survey.cells.getLast().equals(cell)) {
      return false;
    }
    survey.cells.add(cell);
    BlockRef block = world.blockAt(cell.x(), cell.y(), cell.z());
    FxCue puff = new FxCue(CUE, AgilityMoves.args(this).integer("step", survey.cells.size())
        .integer("cap", survey.cap).build());
    cue(block.location().add(0.5D, 0.02D, 0.5D), puff, FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), 3, 0D, 0.05D, 0D, 0.2D, 0D)
        .particle(Particles.dust(SkillMaterial.AGILITY_AIR, 0.5F), 1, 0D, 0.1D, 0D, 0.1D, 0D));
    return true;
  }

  /** Writes the survey as polyline guides, each stretch as long as one guide holds, and loads the first. */
  private void finish(PlayerRef player) {
    Survey survey = surveys.remove(player.uuid());
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    if (survey == null || chalk == null || survey.cells.size() < 2) {
      return;
    }
    List<List<Point>> stretches = new ArrayList<>();
    int start = 0;
    while (start < survey.cells.size() - 1) {
      int low = start;
      int high = survey.cells.size() - 1;
      while (low < high) {
        int mid = (low + high + 1) / 2;
        if (chalk.setGuide(player, Mode.POLYLINE, positions(simplify(survey.cells.subList(start, mid + 1))))) {
          low = mid;
        } else {
          high = mid - 1;
        }
      }
      if (low == start) {
        break;
      }
      stretches.add(simplify(survey.cells.subList(start, low + 1)));
      start = low;
    }
    if (stretches.isEmpty() || !chalk.setGuide(player, Mode.POLYLINE, positions(stretches.getFirst()))) {
      routes.remove(player.uuid());
      return;
    }
    routes.put(player.uuid(), new Route(stretches));
    fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_CALCITE_HIT, 0.5F, 1.4F);
  }

  /** Straight runs collapse to their ends; the tolerance grows until the path fits the wand's control points. */
  static List<Point> simplify(List<Point> cells) {
    double tolerance = FIRST_TOLERANCE;
    List<Point> kept = douglasPeucker(cells, tolerance);
    while (kept.size() > GUIDE_VERTICES) {
      tolerance += FIRST_TOLERANCE;
      kept = douglasPeucker(cells, tolerance);
    }
    return kept;
  }

  private static List<Point> douglasPeucker(List<Point> cells, double tolerance) {
    if (cells.size() <= 2) {
      return List.copyOf(cells);
    }
    Point first = cells.getFirst();
    Point last = cells.getLast();
    int far = 0;
    double farthest = -1D;
    for (int index = 1; index < cells.size() - 1; index++) {
      double distance = offLine(cells.get(index), first, last);
      if (distance > farthest) {
        farthest = distance;
        far = index;
      }
    }
    if (farthest <= tolerance) {
      return List.of(first, last);
    }
    List<Point> head = douglasPeucker(cells.subList(0, far + 1), tolerance);
    List<Point> tail = douglasPeucker(cells.subList(far, cells.size()), tolerance);
    List<Point> joined = new ArrayList<>(head);
    joined.addAll(tail.subList(1, tail.size()));
    return joined;
  }

  private static double offLine(Point point, Point from, Point to) {
    double lx = to.x() - from.x();
    double ly = to.y() - from.y();
    double lz = to.z() - from.z();
    double px = point.x() - from.x();
    double py = point.y() - from.y();
    double pz = point.z() - from.z();
    double length = lx * lx + ly * ly + lz * lz;
    double t = length <= 0D ? 0D : Math.max(0D, Math.min(1D, (px * lx + py * ly + pz * lz) / length));
    double dx = px - lx * t;
    double dy = py - ly * t;
    double dz = pz - lz * t;
    return Math.sqrt(dx * dx + dy * dy + dz * dz);
  }

  private static List<BlockPos> positions(List<Point> points) {
    List<BlockPos> positions = new ArrayList<>(points.size());
    for (Point point : points) {
      positions.add(new BlockPos(point.x(), point.y(), point.z()));
    }
    return positions;
  }

  /**
   * A fill of a surveyed stretch whose path is already built loads the next stretch instead. Master Builder's solid fill
   * of a surveyed stretch lays a road across the route instead of the bare path; outline and wall fills run as Master
   * Builder lays them.
   */
  private boolean intercept(PlayerRef player, WandData guide, @Nullable ItemRef offHand) {
    Route route = routes.get(player.uuid());
    int level = getActiveLevel(player);
    if (route == null || level <= 0 || guide.mode() != Mode.POLYLINE
        || !route.stretches.get(route.index).equals(guide.plan().points())) {
      return false;
    }
    if (route.index + 1 < route.stretches.size() && ArchitectBuilds.openSpots(player.world(),
        ArchitectChalkFill.path(Mode.POLYLINE, guide.plan(), 0D), 1).isEmpty()) {
      return nextStretch(player, route);
    }
    return roadFill(player, guide, offHand, level);
  }

  private boolean nextStretch(PlayerRef player, Route route) {
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    if (chalk == null || !chalk.setGuide(player, Mode.POLYLINE, positions(route.stretches.get(route.index + 1)))) {
      return false;
    }
    route.index++;
    fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_CALCITE_HIT, 0.5F, 1.4F);
    return true;
  }

  private boolean roadFill(PlayerRef player, WandData guide, @Nullable ItemRef offHand, int level) {
    MasterBuilder builder = ArchitectBuilds.find(MasterBuilder.ID, MasterBuilder.class);
    BlockStateRef state = ArchitectBuilds.placedState(offHand);
    if (builder == null || state == null
        || builder.preference(player, MasterBuilder.SHAPE) != ArchitectChalkFill.Shape.DISC) {
      return false;
    }
    int builderLevel = builder.getActiveLevel(player);
    if (builderLevel <= 0 || BuildBatches.isRunning(player)) {
      return false;
    }
    long now = System.currentTimeMillis();
    Deque<Long> recent = roadFills.computeIfAbsent(player.uuid(), (UUID ignored) -> new ArrayDeque<>());
    while (!recent.isEmpty() && now - recent.peekFirst() >= getConfig().fillWindowMillis) {
      recent.pollFirst();
    }
    if (recent.size() >= getConfig().fillsPerWindow) {
      long wait = getConfig().fillWindowMillis - (now - recent.peekFirst());
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.upgrade.architect.master_builder.wait")
          .withMarkup("time", Format.duration(wait, 1)).resolve());
      return true;
    }
    List<Point> road = ArchitectChalkFill.widen(ArchitectChalkFill.path(Mode.POLYLINE, guide.plan(), 0D),
        byLevel(getConfig().roadWidthByLevel, level));
    int limit = byLevel(getConfig().fillBlocksByBuilderLevel, builderLevel);
    List<BlockRef> laid = ArchitectBuilds.openSpots(player.world(), road, limit);
    if (laid.isEmpty()) {
      return false;
    }
    ItemRef unit = offHand.copyWithAmount(1);
    BuildBatch.Builder batch = BuildBatch.of(builder, player)
        .limit(limit)
        .pace(getConfig().blocksPerTick)
        .payFrom(new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)))
        .undoable(WreckingHand.kept(player))
        .onDone((BuildResult result) -> {
          HudStatus.show(player, ArchitectBuilds.report(result));
          WreckingHand.site(player, result.blocks());
        });
    for (BlockRef block : laid) {
      batch.place(block, state, unit);
    }
    if (BuildBatches.start(batch.build())) {
      recent.addLast(now);
      if (recent.size() >= getConfig().fillsPerWindow) {
        HudStatus.cooldown(player.uuid(), this, recent.peekFirst(), getConfig().fillWindowMillis);
      }
    }
    return true;
  }

  private static final class Route {
    private final List<List<Point>> stretches;
    private int index;

    private Route(List<List<Point>> stretches) {
      this.stretches = stretches;
    }
  }

  private static final class Survey {
    private final UUID world;
    private final int cap;
    private final List<Point> cells = new ArrayList<>();

    private Survey(UUID world, int cap) {
      this.world = world;
      this.cap = cap;
    }
  }

  @ConfigDescription("Sprint with a chalk wand to draw a chalk guide along your path, then fill it as a path, road or wall.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Cells one survey records at most at levels 1, 2 and 3.", impact = "Higher values survey longer routes in one run.")
    int[] lengthByLevel = {64, 128, 256};
    @ConfigDoc(value = "Width of a solid road along a survey at levels 1, 2 and 3, in blocks.", impact = "Higher values lay wider roads.")
    int[] roadWidthByLevel = {3, 3, 5};
    @ConfigDoc(value = "Blocks below the feet searched for the ground a step rests on.", impact = "Higher values keep jumps on the ground line.")
    int groundSearch = 4;
    @ConfigDoc(value = "Most blocks one road fill lays at Master Builder levels 1, 2 and 3, as Master Builder's own fills.", impact = "Higher values lay longer roads at once.")
    int[] fillBlocksByBuilderLevel = {64, 160, 320};
    @ConfigDoc(value = "Road fills one player may start within the fill window.", impact = "Higher values allow faster repeated road fills.")
    int fillsPerWindow = 3;
    @ConfigDoc(value = "Length of the road fill window in milliseconds.", impact = "Lower values allow faster repeated road fills.")
    long fillWindowMillis = 10_000L;
    @ConfigDoc(value = "Road blocks laid per tick, before the server-wide cap.", impact = "Higher values finish roads sooner but cost more per tick.")
    int blocksPerTick = 4;
  }
}
