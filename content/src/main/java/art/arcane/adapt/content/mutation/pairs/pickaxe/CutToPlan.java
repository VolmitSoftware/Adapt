package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.ReachMining;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

/**
 * Pickaxes leading Architect, second ability: sneak-mining a natural block inside the chalk rectangle you drew digs out
 * that whole layer of the plan. Each block takes a third of the time the pickaxe needs by hand, so tier, Efficiency and
 * Haste all count, and a durability point is paid per block. Earthshaker yields inside the rectangle and bores as usual
 * outside it.
 */
public final class CutToPlan extends PairAbility<CutToPlan.Config> {
  private static final String LANG = "mutated.signature.pickaxe.architect.second.";
  /** Whether stone cut by the job is discarded instead of dropped; ores always drop. */
  public static final PlayerPreference<CommonPreferences.Toggle> DISCARD = CommonPreferences.toggle("discard",
      Text.key(LANG + "discard"), CommonPreferences.Toggle.OFF);
  private final Map<UUID, Job> jobs = new ConcurrentHashMap<>();
  private Subscription yielding = Subscription.NONE;

  public CutToPlan(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_pickaxe"));
    requires(MasterBuilder.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    yielding.cancel();
    yielding = Earthshaker.yieldTo(this::claims);
  }

  @Override
  public void unregister() {
    yielding.cancel();
    yielding = Subscription.NONE;
    for (Job job : List.copyOf(jobs.values())) {
      job.task.cancel();
    }
    jobs.clear();
    super.unregister();
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, DISCARD);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int side = byLevel(getConfig().maxSideByLevel, level);
    statLore(v, side, 1);
  }

  /** Whether Earthshaker leaves this break to the ability: the player swings a carvable block inside their rectangle. */
  private boolean claims(PlayerRef player, BlockRef origin) {
    return swing(player, origin) != null;
  }

  private @Nullable ArchitectChalkLine.Rect swing(PlayerRef player, BlockRef origin) {
    if (!player.isSneaking() || BonusBreaks.isActive(player) || getActiveLevel(player) <= 0
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || !carvable(origin) || Mutations.farmed(origin)
        || XpProvenance.isPlayerPlaced(origin)) {
      return null;
    }
    ArchitectChalkLine chalk = PairAbility.owned(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    if (chalk == null || !chalk.isEnabled()) {
      return null;
    }
    ArchitectChalkLine.Rect rect = chalk.rectangle(player);
    return rect != null && inside(rect, origin, getConfig().flatDepth) ? rect : null;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    BlockRef origin = e.block();
    ArchitectChalkLine.Rect rect = swing(player, origin);
    if (rect == null || jobs.containsKey(player.uuid())) {
      return;
    }
    fire(player, null, origin.location(), false, new Swing(e, origin, rect));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Job job = jobs.remove(e.player().uuid());
    if (job != null) {
      job.task.cancel();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Swing swing = context(Swing.class);
    if (swing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef pick = player.inventory().mainHand();
    List<BlockRef> cells = layer(player, swing, byLevel(getConfig().maxSideByLevel, use.level()));
    List<Double> costs = new ArrayList<>(cells.size());
    double total = 0D;
    for (BlockRef cell : cells) {
      double cost = cost(player, pick, cell);
      costs.add(cost);
      total += cost;
    }
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    swing.event().setCancelled(true);
    boolean discard = preferenceEnabled(player, DISCARD);
    Job job = new Job(swing.origin(), new ArrayList<>(cells), new ArrayList<>(costs), discard);
    jobs.put(player.uuid(), job);
    job.task = AdaptApi.scheduler().repeatEntity(player, () -> step(player, job), 1L, 1L, () -> jobs.remove(player.uuid(), job));
    if (job.task == null) {
      jobs.remove(player.uuid(), job);
      return Outcome.MISSED;
    }
    announce(player, cells, total, true);
    return Outcome.QUIET;
  }

  /** The carvable blocks of the layer at the swung height, inside the rectangle and the level's window, nearest first. */
  private List<BlockRef> layer(PlayerRef player, Swing swing, int side) {
    ArchitectChalkLine.Rect rect = swing.rect();
    BlockRef origin = swing.origin();
    int x0 = window(origin.x(), rect.min().x(), rect.max().x(), side);
    int z0 = window(origin.z(), rect.min().z(), rect.max().z(), side);
    int x1 = Math.min(rect.max().x(), x0 + side - 1);
    int z1 = Math.min(rect.max().z(), z0 + side - 1);
    List<BlockRef> cells = new ArrayList<>();
    for (int x = x0; x <= x1; x++) {
      for (int z = z0; z <= z1; z++) {
        BlockRef cell = origin.world().blockAt(x, origin.y(), z);
        if (cell.equals(origin) || (carvable(cell) && !skipped(player, cell))) {
          cells.add(cell);
        }
      }
    }
    cells.sort(Comparator.comparingDouble((BlockRef cell) -> distanceSquared(cell, origin)));
    if (!cells.isEmpty() && !cells.getFirst().equals(origin)) {
      cells.remove(origin);
      cells.addFirst(origin);
    }
    return cells;
  }

  /** The first column of a {@code side}-wide window that holds {@code at} and stays inside {@code min} to {@code max}. */
  static int window(int at, int min, int max, int side) {
    int start = at - (side / 2);
    return Math.max(min, Math.min(start, max - side + 1));
  }

  /** Whether the block is natural rock, an ore, or soft ground the plan may dig. */
  static boolean carvable(BlockRef block) {
    Id type = block.type();
    return !block.isAir() && !block.isLiquid() && block.hardness() >= 0F && block.container() == null
        && (PickaxeSignals.NATURAL_ROCK.contains(type) || PickaxeVein.isOre(type) || ExcavationBlocks.isShovelable(type));
  }

  private boolean skipped(PlayerRef player, BlockRef cell) {
    return Mutations.farmed(cell) || XpProvenance.isPlayerPlaced(cell) || !canBlockBreak(player, cell.location());
  }

  /** Whether the block lies in the rectangle: its columns, and its rows (a flat rectangle reaches {@code depth} below). */
  static boolean inside(ArchitectChalkLine.Rect rect, BlockRef block, int depth) {
    if (!block.world().uid().equals(rect.world().uid()) || block.x() < rect.min().x() || block.x() > rect.max().x()
        || block.z() < rect.min().z() || block.z() > rect.max().z()) {
      return false;
    }
    int low = rect.min().y() == rect.max().y() ? rect.min().y() - Math.max(0, depth) : rect.min().y();
    return block.y() >= low && block.y() <= rect.max().y();
  }

  /** Ticks the pickaxe would need to break {@code cell} by hand, divided by the speed factor; 0 when it breaks at once. */
  double cost(PlayerRef player, ItemRef pick, BlockRef cell) {
    double delta = ReachMining.breakDelta(player, pick, cell);
    if (delta <= 0D) {
      return Double.POSITIVE_INFINITY;
    }
    return (1D / Math.min(1D, delta)) / Math.max(0.1D, getConfig().speedFactor);
  }

  private void step(PlayerRef player, Job job) {
    ItemRef pick = player.inventory().mainHand();
    if (!player.isOnline() || !player.world().uid().equals(job.origin.world().uid()) || !ItemKinds.isPickaxe(pick)
        || player.location().position().distanceSquared(job.origin.center().position())
        > (double) getConfig().leashBlocks * getConfig().leashBlocks) {
      stop(player, job);
      return;
    }
    job.age++;
    job.budget += 1D;
    int broken = 0;
    int cost = Math.max(0, getConfig().durabilityPerBlock);
    while (!job.cells.isEmpty() && broken < Math.max(1, getConfig().blocksPerTick)) {
      double need = job.costs.getFirst();
      if (Double.isInfinite(need)) {
        job.cells.removeFirst();
        job.costs.removeFirst();
        continue;
      }
      if (job.budget < need) {
        break;
      }
      if (!BonusBreaks.canCharge(pick, cost + Math.max(1, getConfig().minDurabilityLeft) - 1)) {
        stop(player, job);
        return;
      }
      BlockRef cell = job.cells.removeFirst();
      job.costs.removeFirst();
      job.budget -= need;
      if (!cell.isAir() && carvable(cell) && !skipped(player, cell)) {
        broken += cut(player, cell, pick, cost, job.discard) ? 1 : 0;
      }
    }
    if (job.cells.isEmpty()) {
      stop(player, job);
    } else if (job.age % Math.max(1, getConfig().cueRepeatTicks) == 0) {
      announce(player, List.of(), 0D, false);
    }
  }

  /** Breaks one block through the break checks; stone is thrown away when {@code discard} is on, ore never. */
  private boolean cut(PlayerRef player, BlockRef cell, ItemRef pick, int cost, boolean discard) {
    boolean stone = discard && Earthshaker.isStone(cell.type());
    VEIN_MINED.add(cell);
    try {
      boolean[] broke = new boolean[1];
      if (stone) {
        BonusBreaks.collectDrops(player, () -> broke[0] = BonusBreaks.breakBlockWith(player, cell, pick, cost,
            BonusBreaks.Drops.RETURN));
      } else {
        broke[0] = BonusBreaks.breakBlockWith(player, cell, pick, cost, BonusBreaks.Drops.INVENTORY);
      }
      if (broke[0]) {
        addStat(player, "pickaxe.architect.cut-to-plan.blocks", 1);
      }
      return broke[0];
    } finally {
      VEIN_MINED.remove(cell);
    }
  }

  private void stop(PlayerRef player, Job job) {
    jobs.remove(player.uuid(), job);
    job.task.cancel();
  }

  private void announce(PlayerRef player, List<BlockRef> cells, double total, boolean start) {
    Job job = jobs.get(player.uuid());
    if (job == null) {
      return;
    }
    BlockRef origin = job.origin;
    Vec3 min = new Vec3(origin.x(), origin.y(), origin.z());
    Vec3 max = min;
    for (BlockRef cell : cells) {
      min = new Vec3(Math.min(min.x(), cell.x()), origin.y(), Math.min(min.z(), cell.z()));
      max = new Vec3(Math.max(max.x(), cell.x()), origin.y(), Math.max(max.z(), cell.z()));
    }
    if (start) {
      job.min = min;
      job.max = max;
      job.total = (int) Math.min(Integer.MAX_VALUE, Math.ceil(total));
    } else {
      min = job.min;
      max = job.max;
    }
    FxArgs.Builder args = FxArgs.builder().id("block", origin.type()).vector("min", min)
        .vector("max", new Vec3(max.x() + 1D, max.y() + 1D, max.z() + 1D))
        .integer("ticks", job.total).number("elapsed", job.age);
    cue(origin.center(), new FxCue(PickaxesDeclarations.CUE_CUT_TO_PLAN, args.build()), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          if (start) {
            fallback.sound(Sounds.BLOCK_STONE_BREAK, 0.7F, 0.8F);
          }
          fallback.particle(Particles.blockCrack(origin.state()), 6, 0D, 0D, 0D, 0.6D, 0D);
        });
  }

  private static double distanceSquared(BlockRef a, BlockRef b) {
    double dx = a.x() - b.x();
    double dz = a.z() - b.z();
    return (dx * dx) + (dz * dz);
  }

  private record Swing(BlockBreakEvent event, BlockRef origin, ArchitectChalkLine.Rect rect) {
  }

  private static final class Job {
    final BlockRef origin;
    final List<BlockRef> cells;
    final List<Double> costs;
    final boolean discard;
    double budget;
    int age;
    int total;
    Vec3 min;
    Vec3 max;
    TaskHandle task;

    Job(BlockRef origin, List<BlockRef> cells, List<Double> costs, boolean discard) {
      this.origin = origin;
      this.cells = cells;
      this.costs = costs;
      this.discard = discard;
    }
  }

  @ConfigDescription("Sneak-mining inside your chalk rectangle digs out that whole layer of the plan at three times your pickaxe's speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest side of the layer dug at levels 1, 2 and 3.", impact = "Higher values dig bigger layers in one job.")
    int[] maxSideByLevel = {7, 9, 12};
    @ConfigDoc(value = "How many times faster than the pickaxe's own break speed the layer is dug.", impact = "Higher values finish the job sooner.")
    double speedFactor = 3D;
    @ConfigDoc(value = "Pickaxe durability spent per block dug.", impact = "Higher values wear the pickaxe faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Durability the pickaxe must keep; the job stops rather than go below it.", impact = "Higher values leave the pickaxe sturdier.")
    int minDurabilityLeft = 2;
    @ConfigDoc(value = "Most blocks dug in one tick, kept at or under the server-wide build cap.", impact = "Higher values allow bigger bursts.")
    int blocksPerTick = 64;
    @ConfigDoc(value = "How far below a flat chalk rectangle the plan reaches, in blocks.", impact = "Higher values let a flat plan dig deeper.")
    int flatDepth = 48;
    @ConfigDoc(value = "Blocks you may walk from the swung block before the job stops.", impact = "Higher values let you wander further.")
    int leashBlocks = 24;
    @ConfigDoc(value = "Ticks between repeats of the chalk pulse while a long job runs.", impact = "Higher values redraw the pulse less often.")
    int cueRepeatTicks = 30;
  }
}
