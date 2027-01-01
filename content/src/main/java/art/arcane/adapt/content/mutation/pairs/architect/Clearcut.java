package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

/**
 * Architect leading Axes, third ability: sneak-chop a natural log inside a finished chalk guide and every natural tree
 * whose trunk base stands inside the guide comes down in turn, nearest first, logs and leaves into the inventory and
 * stumps cleared. A tree with any block the player may not break is left whole, and only the first tree pays Axes XP.
 */
public final class Clearcut extends PairAbility<Clearcut.Config> {
  private static final String LANG = "mutated.signature.architect.axes.third.";
  /** Whether a cleared stump gets a sapling from the inventory. */
  public static final PlayerPreference<CommonPreferences.Toggle> REPLANT = CommonPreferences.toggle("replant",
      Text.key(LANG + "replant"), CommonPreferences.Toggle.OFF);
  private final Map<UUID, Clearing> clearing = new ConcurrentHashMap<>();

  public Clearcut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wooden_axe"));
  }

  @Override
  public void unregister() {
    for (Clearing job : List.copyOf(clearing.values())) {
      job.stop();
    }
    clearing.clear();
    super.unregister();
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, REPLANT);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().treesByLevel, level), 1);
    statLore(v, byLevel(getConfig().blocksPerTickByLevel, level), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.NORMAL)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef origin = e.block();
    if (e.protectionProbe() || VEIN_MINED.get(origin) || !AxeFelling.isWood(origin.type()) || !player.isSneaking()
        || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || clearing.containsKey(player.uuid()) || XpProvenance.isPlayerPlaced(origin)) {
      return;
    }
    Site site = site(player, getConfig().maxFootprint);
    if (site == null || !site.contains(origin.x(), origin.z())) {
      return;
    }
    fire(player, null, origin.location(), false, new Swing(e, origin, site));
  }

  @Override
  public Outcome run(BlockUse use) {
    Swing swing = context(Swing.class);
    if (swing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<Timberfall.Tree> trees = trees(player, swing, byLevel(getConfig().treesByLevel, use.level()));
    if (trees.isEmpty()) {
      return Outcome.MISSED;
    }
    swing.event().setCancelled(true);
    boolean replant = use.adaptation().preferenceEnabled(player, REPLANT);
    Clearing job = new Clearing(swing.origin(), new ArrayDeque<>(trees), new ArrayDeque<>(), replant,
        byLevel(getConfig().blocksPerTickByLevel, use.level()), new int[]{0}, new TaskHandle[1]);
    clearing.put(player.uuid(), job);
    job.task()[0] = AdaptApi.scheduler().repeatEntity(player, () -> step(player, job), 1, 1, () -> finish(player, job));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Site site = swing.site();
    cue(swing.origin().location().add(0.5D, 0D, 0.5D), new FxCue(ArchitectDeclarations.Cues.CLEARCUT, FxArgs.builder()
            .vector("min", new Vec3(site.minX(), swing.origin().y(), site.minZ()))
            .vector("max", new Vec3(site.maxX() + 1D, swing.origin().y(), site.maxZ() + 1D)).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.sound(Sounds.ITEM_AXE_STRIP, 0.7F, 0.9F));
    return Outcome.QUIET;
  }

  /**
   * The natural trees to fell, nearest the struck log first and the struck log's own tree always first: trunk bases
   * inside the guide's footprint near the struck log's height, each scanned as Timberfall scans a tree. A tree with a
   * placed log or any block the player may not break is skipped whole; an empty list when the struck tree is one.
   */
  private List<Timberfall.Tree> trees(PlayerRef player, Swing swing, int most) {
    BlockRef origin = swing.origin();
    List<BlockRef> bases = bases(origin.world(), swing.site(), origin);
    BlockRef first = stump(origin);
    bases.remove(first);
    bases.addFirst(first);
    Set<BlockRef> taken = new HashSet<>();
    List<Timberfall.Tree> trees = new ArrayList<>();
    for (BlockRef base : bases) {
      if (trees.size() >= most) {
        break;
      }
      if (taken.contains(base)) {
        continue;
      }
      Timberfall.Tree tree = Timberfall.tree(player, base, getConfig().maxLogsPerTree);
      if (tree == null || anyPlaced(tree.logs()) || fenced(player, tree)) {
        if (base.equals(first)) {
          return List.of();
        }
        continue;
      }
      taken.addAll(tree.logs());
      trees.add(tree);
    }
    return trees;
  }

  /** Lowest logs standing on solid ground in every guide column, within the vertical reach of {@code origin}. */
  private List<BlockRef> bases(WorldRef world, Site site, BlockRef origin) {
    int reach = getConfig().verticalReach;
    int low = Math.max(world.minHeight() + 1, origin.y() - reach);
    int high = Math.min(world.maxHeight() - 1, origin.y() + reach);
    List<BlockRef> bases = new ArrayList<>();
    for (int x = site.minX(); x <= site.maxX(); x++) {
      for (int z = site.minZ(); z <= site.maxZ(); z++) {
        if (!site.contains(x, z)) {
          continue;
        }
        for (int y = low; y <= high; y++) {
          BlockRef block = world.blockAt(x, y, z);
          BlockRef below = world.blockAt(x, y - 1, z);
          if (AxeFelling.isWood(block.type()) && !AxeFelling.isWood(below.type()) && below.isSolid()) {
            bases.add(block);
            break;
          }
        }
      }
    }
    bases.sort(Comparator.comparingDouble((BlockRef base) -> distanceSquared(base, origin)));
    return bases;
  }

  /** One tick of the clearing: breaks up to the level's block budget, tree after tree, logs first. */
  private void step(PlayerRef player, Clearing job) {
    if (!player.isOnline() || !player.world().uid().equals(job.origin().world().uid())
        || player.location().position().distanceSquared(job.origin().center().position())
        > getConfig().leashBlocks * getConfig().leashBlocks) {
      job.stop();
      return;
    }
    int budget = job.perTick();
    while (budget > 0) {
      if (job.blocks().isEmpty() && !next(player, job)) {
        job.stop();
        return;
      }
      BlockRef block = job.blocks().poll();
      Timberfall.Tree tree = job.trees().peek();
      boolean log = tree != null && tree.logs().contains(block);
      ItemRef axe = player.inventory().mainHand();
      int wear = log ? getConfig().durabilityPerLog : 0;
      if (!ItemKinds.isAxe(axe) || (wear > 0 && !BonusBreaks.canCharge(axe, wear))) {
        job.stop();
        return;
      }
      fell(player, block, axe, wear, log && job.felled()[0] > 0);
      budget--;
      if (job.blocks().isEmpty() && tree != null) {
        felled(player, job, tree);
      }
    }
  }

  /** Queues the next tree's blocks, logs bottom first, then its leaves; false when no tree is left. */
  private static boolean next(PlayerRef player, Clearing job) {
    Timberfall.Tree tree = job.trees().peek();
    if (tree == null) {
      return false;
    }
    List<BlockRef> logs = new ArrayList<>(tree.logs());
    logs.sort(Comparator.comparingInt(BlockRef::y));
    job.blocks().addAll(logs);
    job.blocks().addAll(tree.leaves());
    return true;
  }

  /** Breaks one block as the player into the inventory; a log of any tree after the first pays no XP. */
  private void fell(PlayerRef player, BlockRef block, ItemRef axe, int wear, boolean unpaid) {
    if (block.isAir() || !canBlockBreak(player, block.location())) {
      return;
    }
    VEIN_MINED.add(block);
    try {
      if (unpaid) {
        XpProvenance.recordPlacement(block, null);
      }
      if (!BonusBreaks.breakBlockWith(player, block, axe, wear, BonusBreaks.Drops.INVENTORY) && unpaid) {
        XpProvenance.forgetPlacement(block);
      }
    } finally {
      VEIN_MINED.remove(block);
    }
  }

  /** A tree is down: its stump may take a sapling, and the felling shows where it stood. */
  private void felled(PlayerRef player, Clearing job, Timberfall.Tree tree) {
    job.trees().poll();
    job.felled()[0]++;
    addStat(player, "architect.clearcut.trees", 1);
    if (job.replant()) {
      replant(player, tree);
    }
    cue(tree.base().location().add(0.5D, 0D, 0.5D), new FxCue(ArchitectDeclarations.Cues.CLEARCUT, FxArgs.builder()
            .flag("fell", true).id("block", tree.logType()).integer("height", trunkHeight(tree)).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(AdaptApi.platform().host().items().blockState(tree.logType())), 8, 0.4D)
            .sound(Sounds.BLOCK_WOOD_BREAK, 0.7F, 0.9F));
  }

  /** Puts a sapling of the tree's kind from the inventory on its cleared stump, where the player may build. */
  private void replant(PlayerRef player, Timberfall.Tree tree) {
    BlockRef stump = tree.base();
    Id sapling = sapling(tree.logType());
    if (sapling == null || !stump.isAir() || !stump.relative(0, -1, 0).isSolid()
        || !canBlockPlace(player, stump.location()) || player.inventory().removeItem(sapling, 1) != 1) {
      return;
    }
    stump.setType(sapling, true);
    XpProvenance.recordPlacement(stump, player);
  }

  private void finish(PlayerRef player, Clearing job) {
    clearing.remove(player.uuid(), job);
  }

  /** The sapling a log's tree grows from, or null for a log with none. */
  static @Nullable Id sapling(Id log) {
    String path = log.path();
    String stem = path.endsWith("_log") ? path.substring(0, path.length() - 4)
        : path.endsWith("_stem") ? path.substring(0, path.length() - 5) : null;
    if (stem == null || !log.isMinecraft()) {
      return null;
    }
    String item = switch (stem) {
      case "mangrove" -> "mangrove_propagule";
      case "crimson", "warped" -> stem + "_fungus";
      default -> stem + "_sapling";
    };
    Id sapling = Id.minecraft(item);
    return AdaptApi.platform().host().items().isItem(sapling) ? sapling : null;
  }

  /**
   * The footprint of the finished box, circle or sphere guide, or closed polyline, on a chalk wand in the hotbar or off
   * hand, in the player's world, its scan cut to at most {@code most} by {@code most} columns; null without such a guide.
   */
  static @Nullable Site site(PlayerRef player, int most) {
    ChalkWandItem.WandData wand = ArchitectChalkLine.plannedWand(player);
    if (wand == null || !player.world().uid().equals(wand.plan().worldId())) {
      return null;
    }
    if (wand.mode() == ChalkWandItem.Mode.POLYLINE) {
      List<ChalkWandItem.Point> points = new ArrayList<>(wand.plan().points());
      if (points.size() < 4 || !closes(points.getFirst(), points.getLast())) {
        return null;
      }
      points.removeLast();
      int minX = Integer.MAX_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int maxZ = Integer.MIN_VALUE;
      for (ChalkWandItem.Point point : points) {
        minX = Math.min(minX, point.x());
        minZ = Math.min(minZ, point.z());
        maxX = Math.max(maxX, point.x());
        maxZ = Math.max(maxZ, point.z());
      }
      List<ChalkWandItem.Point> polygon = List.copyOf(points);
      return Site.of(minX, minZ, maxX, maxZ, most, (int x, int z) -> inside(polygon, x, z));
    }
    ArchitectChalkLine.Bounds bounds = ArchitectChalkLine.guideBounds(player);
    if (bounds == null || (bounds.mode() == ChalkWandItem.Mode.CIRCLE && bounds.plane() != ChalkWandItem.Plane.XZ)) {
      return null;
    }
    int y = bounds.mode() == ChalkWandItem.Mode.CUBE ? bounds.min().y() : bounds.center().y();
    return Site.of(bounds.min().x(), bounds.min().z(), bounds.max().x(), bounds.max().z(), most,
        (int x, int z) -> bounds.contains(x, y, z));
  }

  private static boolean closes(ChalkWandItem.Point first, ChalkWandItem.Point last) {
    return Math.abs(first.x() - last.x()) <= 1 && Math.abs(first.z() - last.z()) <= 1;
  }

  /** Whether the column's centre lies inside the polygon through the points' block centres. */
  private static boolean inside(List<ChalkWandItem.Point> polygon, int x, int z) {
    boolean in = false;
    for (int i = 0, j = polygon.size() - 1; i < polygon.size(); j = i++) {
      ChalkWandItem.Point a = polygon.get(i);
      ChalkWandItem.Point b = polygon.get(j);
      if ((a.z() > z) != (b.z() > z) && x < ((double) (b.x() - a.x()) * (z - a.z()) / (b.z() - a.z())) + a.x()) {
        in = !in;
      }
    }
    if (in) {
      return true;
    }
    for (ChalkWandItem.Point point : polygon) {
      if (point.x() == x && point.z() == z) {
        return true;
      }
    }
    return false;
  }

  private static int trunkHeight(Timberfall.Tree tree) {
    int top = tree.base().y();
    for (BlockRef log : tree.logs()) {
      top = Math.max(top, log.y());
    }
    return top - tree.base().y() + 1;
  }

  private static BlockRef stump(BlockRef origin) {
    BlockRef stump = origin;
    while (stump.y() > stump.world().minHeight() && stump.relative(0, -1, 0).type().equals(origin.type())) {
      stump = stump.relative(0, -1, 0);
    }
    return stump;
  }

  /**
   * Whether a log or leaf of the tree's kinds touching the scanned tree is one the player may not break. The scan steps
   * around such cells, so without this a tree with one protected log would come down around it.
   */
  private boolean fenced(PlayerRef player, Timberfall.Tree tree) {
    return fenced(player, tree.logs(), tree.logType()) || (tree.leafType() != null && fenced(player, tree.leaves(), tree.leafType()));
  }

  private boolean fenced(PlayerRef player, Set<BlockRef> cells, Id type) {
    for (BlockRef cell : cells) {
      for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
          for (int z = -1; z <= 1; z++) {
            BlockRef near = cell.relative(x, y, z);
            if (!cells.contains(near) && near.type().equals(type) && !canBlockBreak(player, near.location())) {
              return true;
            }
          }
        }
      }
    }
    return false;
  }

  private static boolean anyPlaced(Set<BlockRef> logs) {
    for (BlockRef log : logs) {
      if (XpProvenance.isPlayerPlaced(log)) {
        return true;
      }
    }
    return false;
  }

  private static double distanceSquared(BlockRef a, BlockRef b) {
    double dx = a.x() - b.x();
    double dy = a.y() - b.y();
    double dz = a.z() - b.z();
    return (dx * dx) + (dy * dy) + (dz * dz);
  }

  /** A guide footprint as a column test with its scan rectangle. */
  record Site(int minX, int minZ, int maxX, int maxZ, Columns columns) {
    static Site of(int minX, int minZ, int maxX, int maxZ, int most, Columns columns) {
      return new Site(minX, minZ, Math.min(maxX, minX + most - 1), Math.min(maxZ, minZ + most - 1), columns);
    }

    boolean contains(int x, int z) {
      return x >= minX && x <= maxX && z >= minZ && z <= maxZ && columns.contains(x, z);
    }
  }

  @FunctionalInterface
  interface Columns {
    boolean contains(int x, int z);
  }

  private record Swing(BlockBreakEvent event, BlockRef origin, Site site) {
  }

  private record Clearing(BlockRef origin, Deque<Timberfall.Tree> trees, Deque<BlockRef> blocks, boolean replant,
                          int perTick, int[] felled, TaskHandle[] task) {
    void stop() {
      TaskHandle handle = task[0];
      task[0] = null;
      trees.clear();
      blocks.clear();
      if (handle != null) {
        handle.cancel();
      }
    }
  }

  @ConfigDescription("Sneak-chop a tree inside a finished chalk guide and every natural tree in the guide is felled into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most trees one clearcut fells at levels 1, 2 and 3.", impact = "Higher values clear bigger sites.")
    int[] treesByLevel = {8, 16, 32};
    @ConfigDoc(value = "Blocks broken per tick at levels 1, 2 and 3.", impact = "Higher values clear faster at more server cost.")
    int[] blocksPerTickByLevel = {32, 48, 64};
    @ConfigDoc(value = "Widest guide footprint scanned for trunks, in blocks per side.", impact = "Higher values scan bigger guides at more server cost.")
    int maxFootprint = 64;
    @ConfigDoc(value = "Blocks above and below the chopped log searched for trunk bases.", impact = "Higher values reach trees on steeper ground.")
    int verticalReach = 8;
    @ConfigDoc(value = "Most logs one tree is scanned for.", impact = "Higher values fell bigger trees whole.")
    int maxLogsPerTree = 256;
    @ConfigDoc(value = "Axe durability spent per log.", impact = "Higher values wear the axe faster.")
    int durabilityPerLog = 1;
    @ConfigDoc(value = "The clearing stops when you move this many blocks from where it started.", impact = "Higher values let you walk farther away.")
    double leashBlocks = 48D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
