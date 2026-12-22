package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.adaptation.discovery.StructureSense;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/**
 * Discovery leading Excavation, first ability: sneak and swap hands with a shovel while looking at natural soft ground
 * and the connected soft earth around you is dug out, top layer first, down to whatever is not soft. Suspicious blocks
 * stay where they are and glow for you; between uses suspicious blocks and buried treasure near you are outlined.
 */
public final class Unearth extends PairAbility<Unearth.Config> {
  static final Id CUE = Id.adapt("discovery/unearth");
  private static final String LANG = "mutated.signature.discovery.excavation.first.";
  /** On: a full inventory ends the clear. Off: what does not fit is not dropped. */
  public static final PlayerPreference<CommonPreferences.Toggle> STOP_WHEN_FULL = CommonPreferences.toggle("stop-when-full",
      Text.key(LANG + "stop-when-full"), CommonPreferences.Toggle.OFF);
  private static final Id BURIED_TREASURE = Id.minecraft("buried_treasure");
  private static final Set<Id> SOFT = Set.of(Id.minecraft("dirt"), Id.minecraft("coarse_dirt"),
      Id.minecraft("rooted_dirt"), Id.minecraft("grass_block"), Id.minecraft("podzol"), Id.minecraft("mycelium"),
      Id.minecraft("sand"), Id.minecraft("red_sand"), Id.minecraft("gravel"), Id.minecraft("clay"), Id.minecraft("mud"),
      Id.minecraft("snow"), Id.minecraft("snow_block"), Id.minecraft("soul_sand"), Id.minecraft("soul_soil"));
  private static final int[][] SIDES = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};

  private final Map<UUID, Job> jobs = new ConcurrentHashMap<>();
  private final SenseSweep sweep = new SenseSweep();
  private final Cooldowns pulses = cooldowns();

  public Unearth(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("suspicious_sand"));
    setInterval(250);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, STOP_WHEN_FULL);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
    statLore(v, blocks(level), 2);
    statLore(v, text("not-dropped").resolve(), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return super.hasTickDemand() || sweep.busy();
  }

  @Override
  public void onTick() {
    sweep.tick();
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && pulses.isReady(player.uuid(), getConfig().outlineMillis)) {
        pulses.mark(player.uuid());
        AdaptApi.scheduler().runEntity(player, () -> outline(player));
      }
    }
  }

  /** Outlines suspicious blocks and buried treasure within the level's reach, for the player alone. */
  void outline(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isOnline()) {
      return;
    }
    int reach = outlineReach(level);
    int ticks = (int) (getConfig().outlineMillis / 50L) + getConfig().outlineOverlapTicks;
    Loc at = player.location();
    for (BlockRef block : KeenEyeFinds.around(at, reach, getConfig().outlineLimit, PairFinds::suspicious)) {
      MarkViews.block(getId().toString(), key(block), player, block.location(), block.state(), SkillMaterial.DISCOVERY_BRASS,
          ticks);
    }
    for (StructureSense.Sensed treasure : sweep.nearest(player, getConfig().outlineLimit)) {
      Vec3 center = treasure.bounds().center();
      Loc chest = new Loc(at.world(), center.x(), center.y(), center.z());
      if (chest.distanceSquared(at) <= (double) reach * reach) {
        BlockRef block = at.world().blockAt(chest);
        MarkViews.block(getId().toString(), "treasure-" + key(block), player, block.location(), block.state(),
            SkillMaterial.DISCOVERY_GLINT, ticks);
      }
    }
    if (!sweep.running(player)) {
      sweep.begin(player, reach, List.of(BURIED_TREASURE));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !player.isSneaking() || !ItemKinds.isShovel(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef aimed = aimed(player);
    if (aimed == null) {
      return;
    }
    e.setCancelled(true);
    if (!jobs.containsKey(player.uuid())) {
      fire(player, null, aimed.location(), false, aimed);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Job job = jobs.remove(e.player().uuid());
    if (job != null && job.task != null) {
      job.task.cancel();
    }
    sweep.forget(e.player().uuid());
    pulses.clear(e.player().uuid());
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef start = context(BlockRef.class);
    PlayerRef player = use.player();
    if (start == null || !natural(start)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    List<BlockRef> found = new ArrayList<>();
    List<BlockRef> cells = fill(player, start, reach(level), blocks(level), found);
    for (BlockRef block : found) {
      MarkViews.block(getId().toString(), key(block), player, block.location(), block.state(), SkillMaterial.DISCOVERY_BRASS,
          getConfig().findGlowTicks);
    }
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    Job job = new Job(new ArrayDeque<>(cells), preferenceEnabled(player, STOP_WHEN_FULL));
    jobs.put(player.uuid(), job);
    job.task = AdaptApi.scheduler().repeatEntity(player, () -> step(player, job), 1L, 1L, () -> jobs.remove(player.uuid(), job));
    if (job.task == null) {
      jobs.remove(player.uuid(), job);
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    int ticks = (cells.size() + getConfig().blocksPerTick - 1) / Math.max(1, getConfig().blocksPerTick);
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);
    cue(hand, new FxCue(CUE, FxArgs.builder().id("block", start.type()).number("radius", reach(level))
            .integer("ticks", Math.max(1, ticks)).build()), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(start.state()), 16, reach(level) * 0.3D, 0.2D, reach(level) * 0.3D, 0.1D, 0D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1.0F, 0.5F));
    return Outcome.QUIET;
  }

  /** The natural soft block the player looks at within reach, or null. */
  private @Nullable BlockRef aimed(PlayerRef player) {
    Loc eye = player.eyeLocation();
    BlockRef block = player.world().rayTraceBlock(eye.position(), eye.direction(), getConfig().aimReach, false);
    return block != null && natural(block) ? block : null;
  }

  /**
   * The connected natural soft blocks from {@code start} within {@code reach} of the player, at most {@code cap}, top
   * layer first and nearest first within a layer; suspicious blocks met on the way are added to {@code finds}.
   */
  List<BlockRef> fill(PlayerRef player, BlockRef start, int reach, int cap, List<BlockRef> finds) {
    WorldRef world = start.world();
    Loc center = player.location();
    double reachSquared = (double) reach * reach;
    Set<Long> seen = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>();
    List<BlockRef> cells = new ArrayList<>();
    open.add(start);
    seen.add(pack(start.x(), start.y(), start.z()));
    while (!open.isEmpty() && cells.size() < cap) {
      BlockRef cell = open.removeFirst();
      cells.add(cell);
      for (int[] side : SIDES) {
        int x = cell.x() + side[0];
        int y = cell.y() + side[1];
        int z = cell.z() + side[2];
        if (y < world.minHeight() || y >= world.maxHeight() || !seen.add(pack(x, y, z))
            || distanceSquared(center, x, y, z) > reachSquared || !world.isChunkLoaded(x >> 4, z >> 4)
            || !AdaptApi.scheduler().owns(world, x >> 4, z >> 4)) {
          continue;
        }
        BlockRef next = world.blockAt(x, y, z);
        if (PairFinds.suspicious(next.type())) {
          finds.add(next);
        } else if (natural(next)) {
          open.add(next);
        }
      }
    }
    cells.sort(Comparator.comparingInt((BlockRef cell) -> -cell.y())
        .thenComparingDouble((BlockRef cell) -> distanceSquared(center, cell.x(), cell.y(), cell.z())));
    return cells;
  }

  private void step(PlayerRef player, Job job) {
    ItemRef shovel = player.inventory().mainHand();
    if (!player.isOnline() || !ItemKinds.isShovel(shovel)) {
      stop(player, job);
      return;
    }
    int per = Math.max(1, getConfig().blocksPerDurability);
    int broken = 0;
    while (!job.cells.isEmpty() && broken < Math.max(1, getConfig().blocksPerTick)) {
      BlockRef cell = job.cells.removeFirst();
      if (!natural(cell) || !canBlockBreak(player, cell.location())) {
        continue;
      }
      int cost = (job.dug + 1) % per == 0 ? 1 : 0;
      if (cost > 0 && !BonusBreaks.canCharge(shovel, cost)) {
        stop(player, job);
        return;
      }
      boolean[] broke = new boolean[1];
      List<ItemRef> drops = BonusBreaks.collectDrops(player,
          () -> broke[0] = BonusBreaks.breakBlockWith(player, cell, shovel, cost, BonusBreaks.Drops.RETURN));
      if (!broke[0]) {
        continue;
      }
      job.dug++;
      broken++;
      List<ItemRef> overflow = new ArrayList<>();
      for (ItemRef drop : drops) {
        overflow.addAll(player.inventory().addItem(drop));
      }
      if (!overflow.isEmpty() && job.stopWhenFull) {
        for (ItemRef left : overflow) {
          player.world().dropItem(player.location().position(), left);
        }
        stop(player, job);
        return;
      }
    }
    if (job.cells.isEmpty()) {
      addStat(player, "discovery.excavation.unearth.blocks", job.dug);
      stop(player, job);
    }
  }

  private void stop(PlayerRef player, Job job) {
    jobs.remove(player.uuid(), job);
    if (job.task != null) {
      job.task.cancel();
    }
  }

  /** Soft ground no player placed; dirt paths, farmland and suspicious blocks are never in the list. */
  static boolean natural(BlockRef block) {
    return SOFT.contains(block.type()) && !XpProvenance.wasPlaced(block);
  }

  boolean digging(PlayerRef player) {
    return jobs.containsKey(player.uuid());
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  int blocks(int level) {
    return Math.max(1, byLevel(getConfig().blocksByLevel, level));
  }

  int outlineReach(int level) {
    return Math.max(1, byLevel(getConfig().outlineReachByLevel, level));
  }

  @Override
  public void unregister() {
    for (Job job : List.copyOf(jobs.values())) {
      if (job.task != null) {
        job.task.cancel();
      }
    }
    jobs.clear();
    sweep.close();
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  private static String key(BlockRef block) {
    return block.x() + "," + block.y() + "," + block.z();
  }

  private static long pack(int x, int y, int z) {
    return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
  }

  private static double distanceSquared(Loc center, int x, int y, int z) {
    double dx = x + 0.5D - center.x();
    double dy = y + 0.5D - center.y();
    double dz = z + 0.5D - center.z();
    return (dx * dx) + (dy * dy) + (dz * dz);
  }

  private static final class Job {
    final Deque<BlockRef> cells;
    final boolean stopWhenFull;
    int dug;
    TaskHandle task;

    Job(Deque<BlockRef> cells, boolean stopWhenFull) {
      this.cells = cells;
      this.stopWhenFull = stopWhenFull;
    }
  }

  @ConfigDescription("Sneak and swap hands with a shovel to dig out the connected natural soft ground around you, leaving suspicious blocks in place.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from you the clear reaches at levels 1, 2 and 3, in blocks.", impact = "Higher values clear wider basins.")
    int[] reachByLevel = {7, 11, 15};
    @ConfigDoc(value = "Most blocks one use digs at levels 1, 2 and 3.", impact = "Higher values clear more ground per use.")
    int[] blocksByLevel = {512, 1500, 3000};
    @ConfigDoc(value = "Blocks dug per point of shovel durability.", impact = "Higher values wear the shovel less.")
    int blocksPerDurability = 4;
    @ConfigDoc(value = "Most blocks dug in one tick.", impact = "Higher values finish sooner in bigger bursts.")
    int blocksPerTick = 64;
    @ConfigDoc(value = "How far you can look at the ground to start a clear, in blocks.", impact = "Higher values start clears from farther away.")
    double aimReach = 5D;
    @ConfigDoc(value = "How long suspicious blocks met by a clear glow for you, in ticks.", impact = "Higher values keep the finds marked longer.")
    int findGlowTicks = 600;
    @ConfigDoc(value = "How far suspicious blocks and buried treasure are outlined at levels 1, 2 and 3, in blocks.", impact = "Higher values mark finds farther away.")
    int[] outlineReachByLevel = {32, 48, 64};
    @ConfigDoc(value = "Milliseconds between outline refreshes.", impact = "Higher values search less often.")
    long outlineMillis = 4000L;
    @ConfigDoc(value = "Ticks an outline overlaps the next refresh so it never blinks.", impact = "Higher values hold outlines a little past a refresh.")
    int outlineOverlapTicks = 10;
    @ConfigDoc(value = "Most finds outlined per refresh.", impact = "Lower values mark fewer blocks.")
    int outlineLimit = 32;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 20_000L, 15_000L};
    }
  }
}
