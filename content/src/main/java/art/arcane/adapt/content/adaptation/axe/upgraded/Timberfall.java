package art.arcane.adapt.content.adaptation.axe.upgraded;

import art.arcane.adapt.content.fx.GearRigs;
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
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.world.BlockFlag;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.AxeDropCatch;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.AxeTopple;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

/**
 * Axe Chop, Wood-Miner and Leaf-Miner fused: breaking one log fells the whole tree up its trunk and through its
 * canopy, leaves included, and the drops of logs and leaves go straight into the inventory.
 */
public class Timberfall extends SkillUpgrade<Timberfall.Config> {
  public static final Id ID = Id.adapt("axes/upgrade/timberfall");

  private static final int CANOPY_SEARCH = 2;
  private static final BlockFlag FELLING = new BlockFlag();
  /** Ticks a captured block keeps its drop sink before a break that never came lets it go. */
  static final int CAPTURE_TICKS = 100;
  private static final Consumer<List<ItemRef>> DISCARD = (List<ItemRef> drops) -> {
  };
  private static final Map<BlockRef, Consumer<List<ItemRef>>> CAPTURES = new ConcurrentHashMap<>();
  private static final Map<Id, FellHandler> FELL_HANDLERS = new ConcurrentHashMap<>();

  public Timberfall() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("oak_sapling"));
  }

  @Override
  public void unregister() {
    AxeTopple.landAll();
    super.unregister();
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, AxePreferences.TRIGGER, AxePreferences.WORK, AxePreferences.ITEMS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getMaxLogs(level), 1);
    statLore(v, getMaxLeaves(level), 2);
    statLore(v, getRadius(level), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    if (VEIN_MINED.get(e.block()) || Integrations.isFellingBreak(e)) {
      return;
    }

    PlayerRef p = e.player();
    BlockRef origin = e.block();
    if (!ItemKinds.isAxe(p.inventory().mainHand()) || !AxeFelling.isWood(origin.type())
        || !preference(p, AxePreferences.TRIGGER).accepts(p.isSneaking())) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    VEIN_MINED.add(origin);
    FELLING.add(origin);
    Id logType = origin.type();
    BlockStateRef logData = origin.state();
    double work = preference(p, AxePreferences.WORK).multiplier();
    int maxLogs = Math.max(1, (int) Math.floor(getMaxLogs(level) * work));
    int radius = getRadius(level);
    BlockRef top = AxeFelling.trunkTop(this, origin, getConfig().trunkHeight);
    Set<BlockRef> logs = AxeFelling.scanWood(this, p, origin, radius, maxLogs);
    if (!top.equals(origin) && logs.size() < maxLogs) {
      logs.addAll(AxeFelling.scanWood(this, p, top, radius, maxLogs - logs.size()));
    }
    logs.remove(origin);

    BlockRef canopy = canopyLeaf(top);
    Set<BlockRef> leaves = canopy == null ? Set.of()
        : AxeFelling.floodFoliage(this, p, canopy, getConfig().leafRadius,
            Math.max(1, (int) Math.floor(getMaxLeaves(level) * work)));
    Id leafType = canopy == null ? null : canopy.type();

    if (!AdaptApi.scheduler().runEntity(p, () -> fell(p, origin, logType, logData, logs, leafType, leaves), 1)) {
      VEIN_MINED.remove(origin);
      FELLING.remove(origin);
    }
  }

  /** Whether {@code origin} is the log a Timberfall swing is felling its tree from, while that break is handled. */
  public static boolean fells(BlockRef origin) {
    return FELLING.get(origin);
  }

  /**
   * Scans the natural tree standing on {@code lowestLog} the way a Timberfall swing would at the player's level (at
   * least 1), up to {@code maxLogs} logs plus its canopy. Null when the log was placed by a player, Timberfall is not
   * registered, or the player may not break any cell of the tree.
   */
  public static @Nullable Tree tree(PlayerRef player, BlockRef lowestLog, int maxLogs) {
    Timberfall timberfall = registered();
    if (timberfall == null || maxLogs <= 0 || !AxeFelling.isWood(lowestLog.type())
        || XpProvenance.isPlayerPlaced(lowestLog) || !timberfall.canBlockBreak(player, lowestLog.location())) {
      return null;
    }
    int level = Math.max(1, timberfall.getActiveLevel(player));
    int radius = timberfall.getRadius(level);
    BlockRef top = AxeFelling.trunkTop(timberfall, lowestLog, timberfall.getConfig().trunkHeight);
    Set<BlockRef> logs = new HashSet<>(AxeFelling.scanWood(timberfall, player, lowestLog, radius, maxLogs));
    if (!top.equals(lowestLog) && logs.size() < maxLogs) {
      logs.addAll(AxeFelling.scanWood(timberfall, player, top, radius, maxLogs - logs.size()));
    }
    logs.add(lowestLog);
    BlockRef canopy = timberfall.canopyLeaf(top);
    Set<BlockRef> leaves = canopy == null ? Set.of()
        : AxeFelling.floodFoliage(timberfall, player, canopy, timberfall.getConfig().leafRadius, timberfall.getMaxLeaves(level));
    for (BlockRef cell : logs) {
      if (!timberfall.canBlockBreak(player, cell.location())) {
        return null;
      }
    }
    for (BlockRef cell : leaves) {
      if (!timberfall.canBlockBreak(player, cell.location())) {
        return null;
      }
    }
    return new Tree(lowestLog, lowestLog.type(), Set.copyOf(logs), canopy == null ? null : canopy.type(), Set.copyOf(leaves));
  }

  /**
   * Breaks a scanned tree's logs and leaves as the player, through the felling queue with protection checked per
   * block, and pays the log XP Timberfall pays for a natural tree.
   */
  public static void deliver(PlayerRef player, Tree tree) {
    Timberfall timberfall = registered();
    if (timberfall == null || !player.isOnline()) {
      return;
    }
    List<BlockRef> felled = AxeFelling.fell(timberfall, player, tree.base(), tree.logType(), tree.logs(),
        tree.leafType() == null ? Map.of() : Map.of(tree.leafType(), tree.leaves())).logs();
    timberfall.addStat(player, "axes.timberfall.logs-felled", felled.size() - 1);
    timberfall.xpOnBlocks(player, felled.subList(1, felled.size()), timberfall.getConfig().xpPerLog);
  }

  /**
   * Fells the natural tree standing on {@code base} as a Timberfall swing would at the player's level (level 1 values
   * without it), through the felling queue with protection checked per block, skipping the tree whole when any block
   * is refused. The drops of every log and leaf go to {@code sink}, once per block, instead of the world or the
   * inventory; logs an {@link #onFell} handler takes drop nothing. Pays log XP. False when no natural tree stands there.
   */
  public boolean fell(PlayerRef player, BlockRef base, Consumer<List<ItemRef>> sink) {
    if (!player.isOnline()) {
      return false;
    }
    int level = Math.max(1, getActiveLevel(player));
    Tree tree = tree(player, base, getMaxLogs(level));
    if (tree == null) {
      return false;
    }
    capture(base, tree.logs(), takenOver(player, base, tree.logs()) ? DISCARD : sink);
    capture(base, tree.leaves(), sink);
    deliver(player, tree);
    return true;
  }

  /**
   * Lets {@code handler} take the logs of every natural tree Timberfall fells, before any drop: when it returns true,
   * those logs drop nothing. Registering again under {@code key} replaces the earlier handler; null removes it.
   */
  public static void onFell(Id key, @Nullable FellHandler handler) {
    if (handler == null) {
      FELL_HANDLERS.remove(key);
    } else {
      FELL_HANDLERS.put(key, handler);
    }
  }

  /** Takes over the logs of a fell. */
  @FunctionalInterface
  public interface FellHandler {
    boolean takeOver(PlayerRef player, BlockRef origin, Set<BlockRef> logs);
  }

  private static boolean takenOver(PlayerRef player, BlockRef origin, Set<BlockRef> logs) {
    if (FELL_HANDLERS.isEmpty() || logs.isEmpty() || XpProvenance.isPlayerPlaced(origin)) {
      return false;
    }
    Set<BlockRef> view = Set.copyOf(logs);
    boolean taken = false;
    for (FellHandler handler : FELL_HANDLERS.values()) {
      try {
        taken |= handler.takeOver(player, origin, view);
      } catch (Throwable error) {
        AdaptApi.log().error("Timberfall fell handler failed", error);
      }
    }
    return taken;
  }

  private static void capture(BlockRef origin, Set<BlockRef> blocks, Consumer<List<ItemRef>> sink) {
    if (blocks.isEmpty()) {
      return;
    }
    for (BlockRef block : blocks) {
      CAPTURES.put(block, sink);
    }
    Runnable release = () -> {
      for (BlockRef block : blocks) {
        CAPTURES.remove(block, sink);
      }
    };
    if (!AdaptApi.scheduler().runAt(origin.location(), release, CAPTURE_TICKS)) {
      release.run();
    }
  }

  /** Hands the drops of a captured block to its sink before anything else sees them. */
  @Handle(priority = EventPriority.HIGH)
  public void capture(BlockDropItemEvent e) {
    Consumer<List<ItemRef>> sink = CAPTURES.remove(e.block());
    if (sink == null) {
      return;
    }
    List<ItemRef> drops = new ArrayList<>();
    for (ItemEntityRef item : new ArrayList<>(e.items())) {
      if (e.items().remove(item)) {
        drops.add(item.item().copy());
      }
    }
    if (drops.isEmpty()) {
      return;
    }
    try {
      sink.accept(List.copyOf(drops));
    } catch (Throwable error) {
      AdaptApi.log().error("Timberfall drop sink failed", error);
      for (ItemRef drop : drops) {
        e.block().world().dropItem(e.block().location().add(0.5D, 0.5D, 0.5D).position(), drop);
      }
    }
  }

  /** A natural tree found by {@link #tree}: its lowest log, its log type and logs, and its canopy's leaf type and leaves. */
  public record Tree(BlockRef base, Id logType, Set<BlockRef> logs, @Nullable Id leafType, Set<BlockRef> leaves) {
  }

  private static @Nullable Timberfall registered() {
    return AdaptApi.content().adaptation(ID).filter(Timberfall.class::isInstance).map(Timberfall.class::cast).orElse(null);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDropItemEvent e) {
    PlayerRef p = e.player();
    if (resolveBlockBreakContext(p, e.block().location(), null, true) == null || !ItemKinds.isAxe(p.inventory().mainHand())) {
      return;
    }

    Id broken = e.brokenState().type();
    if (!ItemKinds.isLog(broken) && !ItemKinds.isLeaves(broken)) {
      return;
    }

    AxeDropCatch.Caught caught = AxeDropCatch.transfer(e, p, preference(p, AxePreferences.ITEMS)::accepts);
    if (caught.count() > 0) {
      addStat(p, "axes.timberfall.items-caught", caught.count());
    }
    if (caught.count() > 0 && !caught.flown()) {
      cue(e.block().location().add(0.5D, 0.5D, 0.5D), new FxCue(AxesDeclarations.CUE_DROP_FLY, FxArgs.builder().vector("from", e.block().location().add(0.5D, 0.5D, 0.5D).position())
          .vector("to", p.location().add(0.0D, 1.0D, 0.0D).position()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, p,
          (FxEmitter fallback) -> GearRigs.streak(this, e.block().location().add(0.5D, 0.5D, 0.5D), p.location().add(0.0D, 1.0D, 0.0D).position(),
              GearRigs.VOID, 0.08D, 8, FxKind.AESTHETIC, p, GearRigs.FALLBACK));
    }
  }

  private BlockRef canopyLeaf(BlockRef top) {
    for (int y = 1; y >= -CANOPY_SEARCH; y--) {
      for (int x = -CANOPY_SEARCH; x <= CANOPY_SEARCH; x++) {
        for (int z = -CANOPY_SEARCH; z <= CANOPY_SEARCH; z++) {
          BlockRef candidate = top.relative(x, y, z);
          if (AxeFelling.isFoliage(candidate.type())) {
            return candidate;
          }
        }
      }
    }
    return null;
  }

  private void fell(PlayerRef p, BlockRef origin, Id logType, BlockStateRef logData, Set<BlockRef> logs, Id leafType,
                    Set<BlockRef> leaves) {
    FELLING.remove(origin);
    if (!p.isOnline() || getActiveLevel(p) <= 0 || !ItemKinds.isAxe(p.inventory().mainHand())
        || !p.world().uid().equals(origin.world().uid())
        || (AdaptApi.scheduler().isRegionized()
        && (!AdaptApi.scheduler().owns(p) || !AdaptApi.scheduler().owns(origin.location())))
        || origin.type().equals(logType)) {
      VEIN_MINED.remove(origin);
      return;
    }

    if (takenOver(p, origin, logs)) {
      capture(origin, logs, DISCARD);
    }
    AxeFelling.Felled tree = AxeFelling.fell(this, p, origin, logType, logs,
        leafType == null ? Map.of() : Map.of(leafType, leaves));
    List<BlockRef> felledLogs = tree.logs();
    int felled = felledLogs.size();
    addStat(p, "axes.timberfall.logs-felled", felled);
    xpOnBlocks(p, felledLogs, getConfig().xpPerLog);
    xpOnBlocks(p, tree.leaves().subList(1, tree.leaves().size()), getConfig().xpPerLeaf);
    cue(p, MutationCue.WORK);
    cue(origin.location().add(0.5D, 0.5D, 0.5D), new FxCue(AxesDeclarations.CUE_STUMP_SETTLE,
            FxArgs.builder().id("block", logData.type()).integer("felled", felled).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> fallback
            .ring(Particles.blockCrack(logData), 0.6D, Math.min(12, 4 + felled / 2), -0.45D)
            .sound(Sounds.ENTITY_RAVAGER_STUNNED, 0.3F, 0.6F));
  }

  int getMaxLogs(int level) {
    return getConfig().maxLogsBase + (level * getConfig().maxLogsPerLevel);
  }

  int getMaxLeaves(int level) {
    return getConfig().maxLeavesBase + (level * getConfig().maxLeavesPerLevel);
  }

  int getRadius(int level) {
    return getConfig().radiusBase + level;
  }

  @ConfigDescription("Breaking a log fells the whole tree, leaves included, into your inventory.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Most logs one swing fells, before level scaling.", impact = "Higher values fell larger trees in one swing.")
    int maxLogsBase = 48;
    @ConfigDoc(value = "Logs added to the limit per level.", impact = "Higher values reward higher levels more.")
    int maxLogsPerLevel = 32;
    @ConfigDoc(value = "Most leaves one swing clears, before level scaling.", impact = "Higher values clear wider canopies.")
    int maxLeavesBase = 128;
    @ConfigDoc(value = "Leaves added to the limit per level.", impact = "Higher values reward higher levels more.")
    int maxLeavesPerLevel = 64;
    @ConfigDoc(value = "Log search radius around the broken log and the trunk top, before adding the level.", impact = "Higher values reach farther branches.")
    int radiusBase = 4;
    @ConfigDoc(value = "Tallest trunk followed up from the broken log, in blocks.", impact = "Higher values fell taller trees to the top.")
    int trunkHeight = 32;
    @ConfigDoc(value = "Leaf search radius around the canopy, in blocks.", impact = "Higher values clear wider canopies.")
    int leafRadius = 7;
    @ConfigDoc(value = "Skill XP for each log felled.", impact = "Higher values reward felling.")
    double xpPerLog = 2;
    @ConfigDoc(value = "Skill XP for each leaf cleared.", impact = "Higher values reward clearing canopies.")
    double xpPerLeaf = 0.25;
  }
}
