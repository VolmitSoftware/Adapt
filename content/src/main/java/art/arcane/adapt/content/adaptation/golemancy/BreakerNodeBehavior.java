package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.golem.GolemActResult;
import art.arcane.adapt.content.golem.GolemContext;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMastery;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.golem.GolemToolPlan;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.node.NodeArea;
import art.arcane.adapt.content.golem.node.NodeBehavior;
import art.arcane.adapt.content.golem.node.NodeContainers;
import art.arcane.adapt.content.golem.node.NodeContext;
import art.arcane.adapt.content.golem.node.NodeItemTags;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.content.golem.node.ScanBudget;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiFunction;
import java.util.function.Consumer;

public final class BreakerNodeBehavior implements NodeBehavior {
  private static final Id WATER = Id.minecraft("water");
  private static final Id AIR = Id.minecraft("air");

  private static final Map<Id, BiFunction<GolemContext, BlockRef, BreakerRules.ToolBonus>> TOOL_BONUSES = new ConcurrentHashMap<>();
  private static volatile GolemBreakerCore active;

  private final GolemBreakerCore core;

  BreakerNodeBehavior(GolemBreakerCore core) {
    this.core = Objects.requireNonNull(core);
  }

  static void activate(GolemBreakerCore core) {
    active = core;
  }

  static void deactivate(GolemBreakerCore core) {
    if (active == core) {
      active = null;
    }
  }

  /**
   * Breaks one block with the tool the golem holds, as the owner: the owner's break permission applies and the tool wears
   * unless the owner has masterworked Breaker Core. The drops go to {@code drops}. False when the golem, its tool or the
   * block does not qualify.
   */
  public static boolean breakAs(GolemHandle golem, BlockRef block, PlayerRef owner, Consumer<List<ItemRef>> drops) {
    GolemBreakerCore breaker = active;
    if (breaker == null || golem == null || block == null || owner == null || drops == null || golem.isRetired() || golem.isDormant()
        || !owner.uuid().equals(golem.owner()) || !golem.state().cores().contains(GolemCoreType.BREAKER)) {
      return false;
    }
    MobRef body = golem.entity();
    Adaptation<?> policy = GolemancyRuntime.protectionPolicy().orElse(null);
    ItemRef held = golem.heldTool().orElse(null);
    int level = breaker.ownerEffectLevel(owner.uuid());
    if (body == null || !body.isValid() || policy == null || held == null || !BreakerRules.pickaxe(held) || level < 1
        || !body.location().sameWorld(block.location())) {
      return false;
    }
    Id type = block.type();
    float hardness = breaker.hardness(type);
    if (hardness < 0F || hardness > BreakerRules.maxHardness(breaker.config().maxHardnessByLevel, level) || breaker.blacklist().contains(type)
        || block.isLiquid() || breaker.tileEntity(type) || !block.isPreferredTool(held) || plinth(block) || !policy.canBlockBreak(owner, block.location())) {
      return false;
    }
    BlockStateRef broken = block.state();
    List<ItemRef> dropped = new ArrayList<>(block.drops(held, null));
    block.setType("true".equals(broken.property("waterlogged")) ? WATER : AIR, true);
    if (!breaker.masterworked(owner)) {
      golem.wearHeldTool(() -> ThreadLocalRandom.current().nextDouble());
    }
    drops.accept(dropped);
    return true;
  }

  /**
   * Adds Fortune or Silk Touch levels to the tool Breaker Core mines with. Fortune counts only on natural blocks that are not
   * crops. A second call under {@code source} replaces the first.
   */
  public static Subscription contributeTool(Id source, BiFunction<GolemContext, BlockRef, BreakerRules.ToolBonus> bonus) {
    Id key = Objects.requireNonNull(source);
    BiFunction<GolemContext, BlockRef, BreakerRules.ToolBonus> registered = Objects.requireNonNull(bonus);
    TOOL_BONUSES.put(key, registered);
    return () -> TOOL_BONUSES.remove(key, registered);
  }

  private static ItemRef boosted(GolemContext golem, BlockRef block, ItemRef tool) {
    if (TOOL_BONUSES.isEmpty()) {
      return tool;
    }
    BreakerRules.ToolBonus total = BreakerRules.ToolBonus.NONE;
    for (BiFunction<GolemContext, BlockRef, BreakerRules.ToolBonus> contribution : TOOL_BONUSES.values()) {
      BreakerRules.ToolBonus extra = contribution.apply(golem, block);
      if (extra != null) {
        total = total.plus(extra);
      }
    }
    return BreakerRules.withBonus(tool, total, BreakerRules.naturalNonCrop(block));
  }

  @Override
  public Adaptation<?> policy() {
    return core;
  }

  @Override
  public void scan(NodeContext node, ScanBudget budget) {
    int level = core.ownerEffectLevel(node.owner());
    if (level < 1) {
      return;
    }
    NodeRecord record = node.record();
    Map<Long, GolemTask> open = open(node);
    if (!BreakerRules.filtered(record)) {
      return;
    }
    BreakerRules.Plan plan = plan(level, record);
    for (int index : budget.indices()) {
      Optional<BlockRef> found = node.block(index);
      if (found.isEmpty()) {
        continue;
      }
      BlockRef block = found.get();
      boolean breakable = breakable(block, plan);
      node.candidate(index, breakable);
      GolemTask existing = open.isEmpty() ? null : open.get(NodeContainers.blockKey(block.x(), block.y(), block.z()));
      if (existing != null && !breakable) {
        node.withdraw(existing);
      }
      if (breakable && existing == null && budget.hasTaskRoom()) {
        node.post(node.task(BreakerRules.BREAK, GolemTarget.block(block)).build());
      }
    }
  }

  @Override
  public GolemActResult act(GolemContext golem, GolemTask task) {
    int level = GolemancySupport.ownerLevel(core, golem);
    NodeRecord record = golem.node().orElse(null);
    if (level < 1 || record == null || !BreakerRules.BREAK.equals(task.type()) || !GolemancySupport.covered(record, task)) {
      return GolemActResult.FAILED;
    }
    GolemBreakerCore.Config config = core.config();
    BreakerRules.Plan plan = plan(level, record);
    GolemTarget target = task.target();
    BlockRef block = golem.world().blockAt(target.blockX(), target.blockY(), target.blockZ());
    if (!golem.owns(block.location()) || !breakable(block, plan)) {
      return GolemActResult.FAILED;
    }
    if (!golem.canBreak(block.location())) {
      return GolemActResult.BLOCKED;
    }
    if (golem.actIndex() == 0) {
      stage(golem, block, actIntervalTicks(golem, task));
      return GolemActResult.WORKING;
    }
    boolean silk = BreakerRules.silk(config, level, record);
    boolean fortune = BreakerRules.fortune(config, level, record);
    ItemRef held = golem.toolInUse().orElse(null);
    mine(golem, block, boosted(golem, block, BreakerRules.dropsTool(held, silk, fortune, core.tool(BreakerRules.freeTool(core.pickaxe(level))), core::tool)));
    if (held != null && !core.masterworked(golem.owner())) {
      golem.wearTool();
    }
    golem.workXp(config.workXpPerBlock);
    return GolemActResult.DONE;
  }

  @Override
  public GolemToolPlan tools(GolemContext golem, GolemTask task) {
    int level = GolemancySupport.ownerLevel(core, golem);
    NodeRecord record = golem.node().orElse(null);
    GolemTarget target = task.target();
    WorldRef world = golem.world();
    if (level < 1 || record == null || !BreakerRules.BREAK.equals(task.type())
        || !golem.owns(new Loc(world, target.blockX(), target.blockY(), target.blockZ()))) {
      return GolemToolPlan.NONE;
    }
    BlockRef block = world.blockAt(target.blockX(), target.blockY(), target.blockZ());
    GolemBreakerCore.Config config = core.config();
    return BreakerRules.toolPlan(block::isPreferredTool, core::tool, core.pickaxe(level), BreakerRules.silk(config, level, record),
        BreakerRules.fortune(config, level, record));
  }

  @Override
  public int actIntervalTicks(GolemContext golem, GolemTask task) {
    return BreakerRules.intervalTicks(core.config().intervalTicksByLevel, GolemancySupport.ownerLevel(core, golem));
  }

  /** Shows destroy stages on the block over the golem's swing, where clients draw break waves; the act breaks it. */
  private static void stage(GolemContext golem, BlockRef block, int ticks) {
    BreakWavePort waves = BreakWavePort.current();
    if (!waves.available()) {
      return;
    }
    GolemHandle handle = golem.handle();
    double pace = handle == null ? 1D : GolemWorkSpeed.intervalMultiplier(handle) / GolemMastery.coreSpeed(handle, GolemCoreType.BREAKER);
    waves.start(null, List.of(block), new BreakWaveSpec(1, Math.max(1, (int) Math.round(ticks * pace)), (BlockRef ignored) -> {
    }, null));
  }

  private void mine(GolemContext golem, BlockRef block, ItemRef tool) {
    BlockStateRef broken = block.state();
    List<ItemRef> drops = drops(golem, block, broken, tool);
    Loc at = block.center();
    block.setType("true".equals(broken.property("waterlogged")) ? WATER : AIR, true);
    for (ItemRef item : drops) {
      if (item == null || item.isEmpty() || item.amount() <= 0) {
        continue;
      }
      golem.carry(item).ifPresent(left -> block.world().dropItemNaturally(at.position(), left));
    }
    BreakerFeedback.play(core, golem, at, broken);
  }

  private List<ItemRef> drops(GolemContext golem, BlockRef block, BlockStateRef broken, ItemRef tool) {
    List<ItemRef> drops = new ArrayList<>(block.drops(tool, null));
    if (XpProvenance.isPlayerPlaced(block)) {
      return drops;
    }
    Id type = block.type();
    Id placement = broken.placementItem();
    List<ItemRef> kept = new ArrayList<>(drops.size());
    List<ItemRef> eligible = new ArrayList<>(drops.size());
    for (ItemRef item : drops) {
      if (item == null) {
        continue;
      }
      if (item.type().equals(type) || item.type().equals(placement)) {
        kept.add(item);
      } else {
        eligible.add(item);
      }
    }
    if (!eligible.isEmpty()) {
      kept.addAll(golem.withBonusYield(eligible));
    }
    return kept;
  }

  private BreakerRules.Plan plan(int level, NodeRecord record) {
    return BreakerRules.plan(core.config(), core.blacklist(), level, record, NodeItemTags.shared(), core.tool(core.pickaxe(level)));
  }

  private boolean breakable(BlockRef block, BreakerRules.Plan plan) {
    if (!BreakerRules.wanted(plan.node(), block, plan.tags())) {
      return false;
    }
    Id type = block.type();
    return BreakerRules.minable(type, core.hardness(type), plan) && !block.isLiquid() && !core.tileEntity(type)
        && block.isPreferredTool(plan.tool()) && !plinth(block);
  }

  private static boolean plinth(BlockRef block) {
    return GolemancyRuntime.plinths().map(plinths -> plinths.isPlinthBlock(block)).orElse(false);
  }

  private static Map<Long, GolemTask> open(NodeContext node) {
    List<GolemTask> tasks = node.tasks();
    if (tasks.isEmpty()) {
      return Map.of();
    }
    NodeKey key = node.key();
    NodeRecord record = node.record();
    boolean filtered = BreakerRules.filtered(record);
    Map<Long, GolemTask> open = new HashMap<>(tasks.size() * 2);
    for (GolemTask task : tasks) {
      GolemTarget target = task.target();
      if (!filtered || !NodeArea.covers(key, record, target.x(), target.y(), target.z())) {
        node.withdraw(task);
        continue;
      }
      open.put(NodeContainers.blockKey(target.blockX(), target.blockY(), target.blockZ()), task);
    }
    return open;
  }
}
