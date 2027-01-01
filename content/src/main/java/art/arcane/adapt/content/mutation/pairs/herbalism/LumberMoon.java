package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Herbalism leading Axes, second ability: Harvest Moon's stroke made with an axe. Right-clicking a tree, gourd or stalk
 * fells every natural tree whose trunk stands in reach through Timberfall, nearest first and up to a cap, replants each
 * stump from that tree's own saplings, and reaps the melons, pumpkins, sugar cane, bamboo, cactus and ripe cocoa around.
 */
public final class LumberMoon extends PairAbility<LumberMoon.Config> {
  static final String CUE = "lumber_moon";
  private static final String AGE = "age";
  private static final Set<Id> GOURDS = Set.of(Id.minecraft("melon"), Id.minecraft("pumpkin"));
  private static final Set<Id> STALKS = Set.of(Id.minecraft("sugar_cane"), Id.minecraft("bamboo"), Id.minecraft("cactus"));
  private static final Id COCOA = Id.minecraft("cocoa");
  private static final Id COCOA_BEANS = Id.minecraft("cocoa_beans");
  private static final Id PROPAGULE = Id.minecraft("mangrove_propagule");
  private static final Id AIR = Id.minecraft("air");
  private static final List<BlockFace> FACES = List.of(BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.WEST, BlockFace.EAST);
  private static final Set<Id> SOIL = Set.of(Id.minecraft("dirt"), Id.minecraft("grass_block"), Id.minecraft("podzol"),
      Id.minecraft("coarse_dirt"), Id.minecraft("rooted_dirt"), Id.minecraft("mud"), Id.minecraft("moss_block"),
      Id.minecraft("mycelium"), Id.minecraft("muddy_mangrove_roots"), Id.minecraft("farmland"), Id.minecraft("pale_moss_block"));

  public LumberMoon(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dark_oak_log"));
    requires(Timberfall.ID, HarvestMoon.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().treesByLevel, level), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || e.useBlock() == UseResult.DENY
        || e.clickedBlock() == null) {
      return;
    }
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    HarvestMoon moon = PairAbility.owned(HarvestMoon.ID, HarvestMoon.class);
    if (!trigger(clicked) || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || moon == null || !moon.gestureReady(player)) {
      return;
    }
    if (fire(player, null, clicked.center(), false, clicked)) {
      e.setUseItem(UseResult.DENY);
      e.setUseBlock(UseResult.DENY);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef center = context(BlockRef.class);
    Timberfall timberfall = PairAbility.owned(Timberfall.ID, Timberfall.class);
    HarvestMoon moon = PairAbility.owned(HarvestMoon.ID, HarvestMoon.class);
    PlayerRef player = use.player();
    if (center == null || timberfall == null || moon == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double radius = byLevel(getConfig().radiusByLevel, level);
    if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(center.location(), radius, radius)) {
      return Outcome.MISSED;
    }
    List<BlockRef> bases = new ArrayList<>();
    List<BlockRef> crops = new ArrayList<>();
    scan(center, radius, bases, crops);
    bases.sort(Comparator.comparingDouble((BlockRef base) -> flatDistance(center, base)));
    Set<BlockRef> taken = new HashSet<>();
    List<Timberfall.Tree> trees = new ArrayList<>();
    for (BlockRef base : bases) {
      if (trees.size() >= byLevel(getConfig().treesByLevel, level)) {
        break;
      }
      if (taken.contains(base)) {
        continue;
      }
      Timberfall.Tree tree = Timberfall.tree(player, base, getConfig().scanLogs);
      if (tree != null && !claimedEdge(player, tree)) {
        taken.addAll(tree.logs());
        trees.add(tree);
      }
    }
    crops.removeIf((BlockRef crop) -> Mutations.farmed(crop) || !canBlockBreak(player, crop.location())
        || !ProtectionProbes.attemptBlockBreakProbe(player, crop));
    if (trees.isEmpty() && crops.isEmpty()) {
      return Outcome.MISSED;
    }
    for (Timberfall.Tree tree : trees) {
      long delay = (long) Math.floor(flatDistance(center, tree.base()) / getConfig().ringBlocksPerTick);
      Runnable fell = () -> fell(timberfall, player, tree);
      if (delay <= 0L || !AdaptApi.scheduler().runAt(tree.base().location(), fell, delay)) {
        fell.run();
      }
    }
    reap(player, center, crops);
    moon.markGesture(player);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "herbalism.lumber-moon.trees", trees.size());
    cue(player, center, radius, trees.size());
    return Outcome.QUIET;
  }

  /** Trunk bases and reapable crops in a column scan of the circle, each column read once. */
  private void scan(BlockRef center, double radius, List<BlockRef> bases, List<BlockRef> crops) {
    int reach = (int) Math.ceil(radius);
    int height = getConfig().heightRange;
    WorldRef world = center.world();
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        if (dx * dx + dz * dz > radius * radius || !world.isChunkLoaded((center.x() + dx) >> 4, (center.z() + dz) >> 4)) {
          continue;
        }
        for (int dy = height; dy >= -height; dy--) {
          BlockRef block = center.relative(dx, dy, dz);
          Id type = block.type();
          Id below = block.relative(0, -1, 0).type();
          if (trunk(type) && !ItemKinds.isLog(below) && !ItemKinds.isLeaves(below) && !below.equals(AIR)) {
            bases.add(block);
          } else if (GOURDS.contains(type) || (STALKS.contains(type) && below.equals(type)) || ripeCocoa(block)) {
            crops.add(block);
          }
        }
      }
    }
  }

  private void fell(Timberfall timberfall, PlayerRef player, Timberfall.Tree tree) {
    if (!player.isOnline()) {
      return;
    }
    Replant replant = new Replant(player, stumps(tree));
    if (timberfall.fell(player, tree.base(), replant::take)) {
      damageHand(player, tree.logs().size());
      if (!AdaptApi.scheduler().runAt(tree.base().location(), replant::flush, getConfig().replantWaitTicks)) {
        replant.flush();
      }
    }
  }

  /** Breaks the crops top down, a budget a tick, and charges the axe for the stalk blocks at the end. */
  private void reap(PlayerRef player, BlockRef center, List<BlockRef> crops) {
    if (crops.isEmpty()) {
      return;
    }
    crops.sort(Comparator.comparingInt((BlockRef crop) -> -crop.y()));
    int perTick = Math.max(1, getConfig().stalksPerTick);
    int batches = (crops.size() + perTick - 1) / perTick;
    AtomicInteger reaped = new AtomicInteger();
    for (int batch = 0; batch < batches; batch++) {
      List<BlockRef> part = crops.subList(batch * perTick, Math.min(crops.size(), (batch + 1) * perTick));
      boolean last = batch == batches - 1;
      Runnable work = () -> {
        for (BlockRef crop : part) {
          if (reapOne(player, crop)) {
            reaped.incrementAndGet();
          }
        }
        if (last) {
          int per = Math.max(1, getConfig().stalksPerDurability);
          damageHand(player, (reaped.get() + per - 1) / per);
        }
      };
      if (batch == 0 || !AdaptApi.scheduler().runAt(center.location(), work, batch)) {
        work.run();
      }
    }
  }

  private boolean reapOne(PlayerRef player, BlockRef crop) {
    if (!player.isOnline()) {
      return false;
    }
    Id type = crop.type();
    ItemRef axe = player.inventory().mainHand();
    if (type.equals(COCOA)) {
      if (!ripeCocoa(crop)) {
        return false;
      }
      List<ItemRef> drops = new ArrayList<>(crop.drops(axe, player));
      crop.setState(crop.state().with(AGE, "0"), true);
      boolean replanted = false;
      for (ItemRef drop : drops) {
        if (!replanted && drop.type().equals(COCOA_BEANS) && drop.amount() > 0) {
          drop.setAmount(drop.amount() - 1);
          replanted = true;
        }
        give(player, drop);
      }
      return true;
    }
    if (!GOURDS.contains(type) && !STALKS.contains(type)) {
      return false;
    }
    List<ItemRef> drops = crop.drops(axe, player);
    crop.setType(AIR, true);
    for (ItemRef drop : drops) {
      give(player, drop);
    }
    return true;
  }

  private static void give(PlayerRef player, ItemRef item) {
    if (item == null || item.isEmpty() || item.amount() <= 0) {
      return;
    }
    for (ItemRef rest : player.inventory().addItem(item)) {
      player.world().dropItem(player.location().position(), rest);
    }
  }

  /** The lowest logs of the tree: one for a single trunk, four for a 2x2. */
  private static List<BlockRef> stumps(Timberfall.Tree tree) {
    List<BlockRef> stumps = new ArrayList<>();
    for (BlockRef log : tree.logs()) {
      if (!tree.logs().contains(log.relative(0, -1, 0)) && log.y() == tree.base().y()) {
        stumps.add(log);
      }
    }
    stumps.sort(Comparator.comparingInt(BlockRef::x).thenComparingInt(BlockRef::z));
    return stumps;
  }

  /**
   * Whether a log or leaf of this tree touches a cell of its own kind the player may not break. Timberfall's scan
   * leaves refused cells out instead of refusing the tree, so a tree reaching into a claim would be felled in part.
   */
  private boolean claimedEdge(PlayerRef player, Timberfall.Tree tree) {
    return claimedEdge(player, tree.logs(), tree.logType()) || (tree.leafType() != null
        && claimedEdge(player, tree.leaves(), tree.leafType()));
  }

  private boolean claimedEdge(PlayerRef player, Set<BlockRef> cells, Id type) {
    for (BlockRef cell : cells) {
      for (BlockFace face : FACES) {
        BlockRef next = cell.relative(face);
        if (!cells.contains(next) && next.type().equals(type) && !canBlockBreak(player, next.location())) {
          return true;
        }
      }
    }
    return false;
  }

  private static boolean trunk(Id type) {
    return ItemKinds.isLog(type) && !type.path().startsWith("stripped_");
  }

  private static boolean trigger(BlockRef block) {
    Id type = block.type();
    return trunk(type) || GOURDS.contains(type) || STALKS.contains(type) || ripeCocoa(block);
  }

  private static boolean ripeCocoa(BlockRef block) {
    return block.type().equals(COCOA) && "2".equals(block.state().property(AGE));
  }

  private static boolean sapling(Id type) {
    return type.path().endsWith("_sapling") || type.equals(PROPAGULE);
  }

  private static double flatDistance(BlockRef a, BlockRef b) {
    return Math.hypot(a.x() - b.x(), a.z() - b.z());
  }

  /** Harvest Moon's golden ring runs out across the ground at the speed the trunks fall. */
  private void cue(PlayerRef player, BlockRef center, double radius, int trees) {
    FxArgs args = FxArgs.builder().number("radius", radius).number("speed", getConfig().ringBlocksPerTick)
        .integer("trees", trees).build();
    HerbalismFidelity.cue(this, center.location().add(0.5D, 0D, 0.5D), CUE, args, FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .ring(Particles.dust(SkillMaterial.HERBALISM_POLLEN, 0.9F), radius * 0.5D, 24, 0.1D)
            .ring(Particles.dust(SkillMaterial.AXES_BARK, 0.7F), radius, 32, 0.1D)
            .sound(Sounds.ITEM_AXE_STRIP, 0.8F, 0.7F));
  }

  /** One fell's saplings, planted into its stumps as they clear; what is left goes to the player. */
  private final class Replant {
    private final PlayerRef player;
    private final List<BlockRef> stumps;
    private final List<ItemRef> saplings = new ArrayList<>();
    private final Set<BlockRef> planted = new HashSet<>();
    private boolean flushed;

    private Replant(PlayerRef player, List<BlockRef> stumps) {
      this.player = player;
      this.stumps = stumps;
    }

    private synchronized void take(List<ItemRef> drops) {
      for (ItemRef drop : drops) {
        if (drop != null && !drop.isEmpty() && sapling(drop.type()) && !flushed) {
          saplings.add(drop.copy());
        } else {
          give(player, drop);
        }
      }
      plant();
    }

    private synchronized void flush() {
      plant();
      flushed = true;
      for (ItemRef left : saplings) {
        give(player, left);
      }
      saplings.clear();
    }

    private void plant() {
      for (BlockRef stump : stumps) {
        ItemRef seed = saplings.isEmpty() ? null : saplings.get(0);
        if (seed == null) {
          return;
        }
        if (planted.contains(stump) || !stump.type().equals(AIR) || !SOIL.contains(stump.relative(0, -1, 0).type())
            || !canBlockPlace(player, stump.location()) || !ProtectionProbes.attemptBlockPlaceProbe(player, stump)) {
          continue;
        }
        stump.setType(seed.type(), true);
        planted.add(stump);
        if (seed.amount() <= 1) {
          saplings.remove(0);
        } else {
          seed.setAmount(seed.amount() - 1);
        }
      }
    }
  }

  @ConfigDescription("Right-click a tree, gourd or stalk with an axe to fell every natural tree around you through Timberfall and replant the stumps; gourds, stalks and ripe cocoa are reaped too.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach from the clicked block that trunks, gourds and stalks are taken from at levels 1, 2 and 3, in blocks.", impact = "Higher values clear a wider grove per stroke.")
    double[] radiusByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Most trees one stroke fells at levels 1, 2 and 3; a 2x2 tree counts once.", impact = "Higher values fell more of a forest per stroke.")
    int[] treesByLevel = {4, 6, 8};
    @ConfigDoc(value = "Blocks above and below the clicked block the column scan reads.", impact = "Higher values reach trees on steeper slopes.")
    int heightRange = 6;
    @ConfigDoc(value = "Most logs read when a trunk is checked against the trees already taken.", impact = "Higher values keep very large trees from being counted twice.")
    int scanLogs = 512;
    @ConfigDoc(value = "Stalk, gourd and cocoa blocks reaped for one point of axe durability.", impact = "Higher values wear the axe less on fields.")
    int stalksPerDurability = 4;
    @ConfigDoc(value = "Most stalk, gourd and cocoa blocks reaped in one tick.", impact = "Lower values spread a big field over more ticks.")
    int stalksPerTick = 64;
    @ConfigDoc(value = "Blocks the ring and the felling wave travel per tick from the clicked block.", impact = "Higher values drop the whole grove sooner.")
    double ringBlocksPerTick = 1D;
    @ConfigDoc(value = "Ticks after a fell begins that unplanted saplings are handed to you.", impact = "Higher values give tall trees longer to clear their stumps.")
    long replantWaitTicks = 40L;

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 3_000L, 3_000L};
    }
  }
}
