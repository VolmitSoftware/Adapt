package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Axes leading Excavation, first ability: a Worldsplitter throw that lands in natural soft ground keeps boring on along
 * its heading, digging a tunnel one wide and two tall into your inventory, then bursts up under the nearest hostile
 * creature or player at the far end and flies home.
 */
public final class SappersThrow extends PairAbility<SappersThrow.Config> {
  private static final Id KEY = Id.adapt("axes/pair/sappers_throw");
  private final Map<UUID, Job> jobs = playerState();

  public SappersThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("minecart"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(KEY, this::impact);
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
    statLore(v, byLevel(getConfig().lengthByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().smashBonusByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    for (Job job : List.copyOf(jobs.values())) {
      stop(job);
    }
    jobs.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    BlockRef block = impact.hitBlock();
    if (block == null || impact.hitEntity() != null || getActiveLevel(player) <= 0
        || !player.world().uid().equals(impact.at().world().uid()) || jobs.containsKey(player.uuid())
        || !diggable(player, block)) {
      return;
    }
    fire(player, null, block.location(), Mutations.farmed(block), impact);
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact impact = context(AxesKit.Impact.class);
    PlayerRef player = use.player();
    if (impact == null || impact.hitBlock() == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    List<Column> columns = plan(player, impact, impact.hitBlock(), byLevel(getConfig().lengthByLevel, level));
    ItemRef axe = AxesKit.carriedAxe(player, impact.axe());
    if (columns.isEmpty() || axe == null) {
      return Outcome.MISSED;
    }
    int cost = wear(axe, durabilityFor(cells(columns), getConfig().blocksPerDurability));
    if (cost > 0) {
      AxesKit.restamp(player, impact.axe(), axe);
    }
    Id held = AxesKit.hold(player, impact.axe());
    if (held == null) {
      return Outcome.MISSED;
    }
    if (impact.flying() != null) {
      AxeThrow.returnIn(impact.axe(), 1);
    }
    Job job = new Job(player, held, impact.axeType(), columns, impact.at(), level);
    jobs.put(player.uuid(), job);
    int ticks = Math.max(1, (columns.size() + getConfig().columnsPerTick - 1) / Math.max(1, getConfig().columnsPerTick));
    Vec3 heading = columns.size() > 1 ? columns.get(columns.size() - 1).floor().center().position()
        .subtract(columns.get(0).floor().center().position()) : Vec3.ZERO;
    Id block = impact.hitBlock().type();
    cue(impact.at(), new FxCue(AxesDeclarations.CUE_SAPPERS_THROW, FxArgs.builder().vector("direction", flat(heading))
        .integer("length", columns.size()).integer("ticks", ticks + 2).id("block", block).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .burst(Particles.blockCrack(impact.hitBlock().state()), 10, 0.3D)
            .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 0.8F));
    job.task = AdaptApi.scheduler().repeatEntity(player, () -> step(job), 1L, 1L, () -> stop(job));
    if (job.task == null) {
      jobs.remove(player.uuid(), job);
      AxesKit.deliver(player, held);
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** The columns the tunnel will dig: each a floor cell and a head cell, ending where the ground stops being soft. */
  private List<Column> plan(PlayerRef player, AxesKit.Impact impact, BlockRef origin, int length) {
    Vec3 velocity = impact.velocity();
    double hx = velocity.x();
    double hz = velocity.z();
    if (Math.max(Math.abs(hx), Math.abs(hz)) < getConfig().minHeading) {
      Vec3 look = player.eyeLocation().direction();
      hx = look.x();
      hz = look.z();
    }
    double scale = Math.max(Math.abs(hx), Math.abs(hz));
    if (scale < getConfig().minHeading) {
      return List.of();
    }
    boolean fromAbove = impact.at().y() >= origin.y() + getConfig().topFaceHeight && velocity.y() < 0D;
    int floorY = origin.y() - (fromAbove ? getConfig().surfaceDrop : 0);
    WorldRef world = origin.world();
    List<Column> columns = new ArrayList<>(length);
    for (int step = 0; step < length; step++) {
      int x = (int) Math.floor(origin.x() + 0.5D + hx / scale * step);
      int z = (int) Math.floor(origin.z() + 0.5D + hz / scale * step);
      BlockRef floor = world.blockAt(x, floorY, z);
      BlockRef head = world.blockAt(x, floorY + 1, z);
      if (!diggable(player, floor) || !(open(head) || diggable(player, head))) {
        break;
      }
      columns.add(new Column(floor, head));
    }
    return columns;
  }

  /** One durability point for every {@code perDurability} blocks dug. */
  static int durabilityFor(int blocks, int perDurability) {
    return blocks / Math.max(1, perDurability);
  }

  private static int cells(List<Column> columns) {
    int count = 0;
    for (Column column : columns) {
      count += 1 + (open(column.head()) ? 0 : 1);
    }
    return count;
  }

  /** Natural soft ground the player may break: not placed, not a block entity, not a fluid. */
  private boolean diggable(PlayerRef player, BlockRef block) {
    return ExcavationBlocks.isShovelable(block.type()) && !block.isLiquid() && !XpProvenance.wasPlaced(block)
        && block.blockEntityData() == null && canBlockBreak(player, block.location());
  }

  private static boolean open(BlockRef block) {
    return !ExcavationBlocks.isShovelable(block.type()) && (block.isAir() || (block.isPassable() && !block.isLiquid()));
  }

  private void step(Job job) {
    PlayerRef player = job.player;
    if (!player.isOnline()) {
      stop(job);
      return;
    }
    ItemRef shovel = shovel(job.axeType);
    int reach = Math.min(Math.max(1, getConfig().columnsPerTick), Math.max(1, getConfig().buildBlocksPerTick / 2));
    for (int i = 0; i < reach && job.next < job.columns.size() && !job.stopped; i++) {
      Column column = job.columns.get(job.next++);
      if (dig(job, column.floor(), shovel, true) && dig(job, column.head(), shovel, false)) {
        job.reached = column.floor();
      } else {
        job.stopped = true;
      }
    }
    if (job.stopped || job.next >= job.columns.size()) {
      finish(job);
    }
  }

  /** True when the cell is open, was dug, or was left under a creature; false ends the tunnel. */
  private boolean dig(Job job, BlockRef cell, ItemRef shovel, boolean floor) {
    if (open(cell)) {
      return !floor;
    }
    PlayerRef player = job.player;
    if (!diggable(player, cell)) {
      return false;
    }
    if (supportsCreature(cell)) {
      return true;
    }
    return BonusBreaks.breakBlockWith(player, cell, shovel, 0, BonusBreaks.Drops.INVENTORY);
  }

  private boolean supportsCreature(BlockRef cell) {
    Vec3 top = cell.center().position().add(0D, 1D, 0D);
    for (EntityRef nearby : cell.world().entitiesIn(Box.around(top, 0.5D, 0.7D, 0.5D),
        (EntityRef entity) -> entity instanceof LivingRef living && !living.isDead())) {
      Loc at = nearby.location();
      if (at.blockX() == cell.x() && at.blockZ() == cell.z() && at.y() >= cell.y() + 1D - getConfig().standTolerance
          && at.y() <= cell.y() + 1D + getConfig().standTolerance) {
        return true;
      }
    }
    return false;
  }

  private void finish(Job job) {
    stop(job);
    PlayerRef player = job.player;
    Loc from = job.reached == null ? job.start : job.reached.center();
    LivingRef target = job.reached == null ? null : nearest(player, from);
    Loc burst = target == null ? from : target.location();
    int clods = 0;
    if (target != null) {
      clods = erupt(player, target, burst, job.level);
    }
    homeward(job, burst, clods);
  }

  private @Nullable LivingRef nearest(PlayerRef player, Loc from) {
    return AxesKit.around(player, from, getConfig().eruptReach).stream()
        .filter((LivingRef candidate) -> eligible(player, candidate, from.position()))
        .min(Comparator.comparingDouble((LivingRef candidate) -> candidate.location().position().distanceSquared(from.position())))
        .orElse(null);
  }

  private boolean eligible(PlayerRef player, LivingRef target, Vec3 from) {
    return target.isValid() && !target.isDead() && (target instanceof PlayerRef || target.has(EntityTrait.ENEMY))
        && TargetRules.harmable(this, player, target)
        && allows(ProtectionCheck.INTERACT, player, target.location(), target)
        && clear(target.world(), from, target.location().position().add(0D, getConfig().footLift, 0D));
  }

  /** Only air and natural soft ground lie between the tunnel's end and the creature's feet. */
  private boolean clear(WorldRef world, Vec3 from, Vec3 to) {
    Vec3 span = to.subtract(from);
    double length = span.length();
    int samples = Math.max(1, (int) Math.ceil(length / getConfig().sightStep));
    for (int i = 1; i < samples; i++) {
      Vec3 point = from.add(span.multiply((double) i / samples));
      BlockRef block = world.blockAt((int) Math.floor(point.x()), (int) Math.floor(point.y()), (int) Math.floor(point.z()));
      if (!(block.isAir() || block.isPassable() || (ExcavationBlocks.isShovelable(block.type()) && !XpProvenance.wasPlaced(block)))) {
        return false;
      }
    }
    return true;
  }

  /** The axe breaks surface under {@code target}; returns the number of clods thrown. */
  private int erupt(PlayerRef player, LivingRef target, Loc at, int level) {
    Worldsplitter splitter = owned(Worldsplitter.ID, Worldsplitter.class);
    int splitLevel = splitter == null ? 0 : Math.max(1, AxesKit.level(player, splitter));
    double smash = splitter == null ? getConfig().fallbackSmash : splitter.getSmashDamage(splitLevel);
    double damage = smash * (1D + byLevel(getConfig().smashBonusByLevel, level));
    double lift = target instanceof PlayerRef ? getConfig().playerLiftBlocks : getConfig().liftBlocks;
    AdaptApi.scheduler().runEntity(target, () -> {
      AbilityDamage.deal(target, damage, player);
      AxesKit.addSunder(player, target, Math.max(1, AxesKit.sunderCap(player)));
      target.setVelocity(new Vec3(0D, HangingMoment.launchSpeed(lift), 0D));
    });
    double clodDamage = byLevel(getConfig().clodDamageByLevel, level);
    for (LivingRef other : AxesKit.around(player, at, getConfig().clodRadius)) {
      if (other.uuid().equals(target.uuid()) || other.isDead() || !other.isValid()
          || !(other instanceof PlayerRef || !TargetRules.claimed(other)) || !TargetRules.harmable(this, player, other)) {
        continue;
      }
      AdaptApi.scheduler().runEntity(other, () -> AbilityDamage.deal(other, clodDamage, player));
    }
    return byLevel(getConfig().clodsByLevel, level);
  }

  /** The axe flies from where it surfaced to the thrower and is handed back on arrival. */
  private void homeward(Job job, Loc from, int clods) {
    PlayerRef player = job.player;
    int ticks = (int) Math.max(getConfig().minReturnTicks, Math.min(getConfig().maxReturnTicks,
        Math.ceil(from.distance(player.location()) / Math.max(0.1D, getConfig().returnSpeed))));
    AdaptApi.scheduler().runEntity(player, () -> AxesKit.deliver(player, job.held), ticks);
    BlockRef under = from.world().blockAt(from.blockX(), from.blockY() - 1, from.blockZ());
    Id block = under.type();
    ItemRef axe = AdaptApi.platform().host().items().create(job.axeType, 1);
    cue(from, new FxCue(AxesDeclarations.CUE_SAPPERS_THROW, FxArgs.builder().flag("erupt", true).integer("clods", clods)
        .integer("ticks", ticks).id("block", block)
        .vector("to", player.location().add(0D, AxesKit.RETURN_HEIGHT, 0D).position()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter plain) -> {
          plain.burst(Particles.blockCrack(under.state()), clods > 0 ? 14 : 6, 0.35D).sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.9F, 0.6F);
          AxesKit.returnArc(this, player, axe, from, ticks, GearRigs.FALLBACK, () -> {
          });
        });
  }

  private void stop(Job job) {
    jobs.remove(job.player.uuid(), job);
    if (job.task != null) {
      job.task.cancel();
    }
  }

  /** The plain shovel of the axe's tier: breaks with no enchantments, so drops equal the blocks dug. */
  private static ItemRef shovel(Id axe) {
    String path = axe.isMinecraft() && axe.path().endsWith("_axe") ? axe.path() : "iron_axe";
    return AdaptApi.platform().host().items().create(Id.minecraft(path.substring(0, path.length() - "_axe".length()) + "_shovel"), 1);
  }

  private static Vec3 flat(Vec3 heading) {
    Vec3 level = new Vec3(heading.x(), 0D, heading.z());
    return level.length() < 1.0E-6D ? Vec3.ZERO : level.normalize();
  }

  /** Charges up to {@code cost} durability, never breaking the axe; the charge made. */
  private static int wear(ItemRef axe, int cost) {
    if (cost <= 0 || axe.isEmpty() || axe.isUnbreakable() || axe.maxDamage() <= 0) {
      return 0;
    }
    int paid = Math.max(0, Math.min(cost, axe.maxDamage() - 1 - axe.damage()));
    axe.setDamage(axe.damage() + paid);
    return paid;
  }

  private record Column(BlockRef floor, BlockRef head) {
  }

  private static final class Job {
    private final PlayerRef player;
    private final Id held;
    private final Id axeType;
    private final List<Column> columns;
    private final Loc start;
    private final int level;
    private int next;
    private boolean stopped;
    private @Nullable BlockRef reached;
    private volatile @Nullable TaskHandle task;

    private Job(PlayerRef player, Id held, Id axeType, List<Column> columns, Loc start, int level) {
      this.player = player;
      this.held = held;
      this.axeType = axeType;
      this.columns = columns;
      this.start = start;
      this.level = level;
    }
  }

  @ConfigDescription("A Worldsplitter throw that lands in soft ground bores a tunnel onward, then erupts under the nearest enemy at its end.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tunnel length in blocks at levels 1, 2 and 3.", impact = "Higher values bore farther per throw.")
    int[] lengthByLevel = {8, 12, 16};
    @ConfigDoc(value = "Blocks around the tunnel's end in which an enemy is struck.", impact = "Higher values catch enemies farther from the end.")
    double eruptReach = 3D;
    @ConfigDoc(value = "Share of the Worldsplitter smash added to the eruption at levels 1, 2 and 3.", impact = "Higher values make the eruption hit harder.")
    double[] smashBonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Smash damage used when Worldsplitter is not registered.", impact = "Higher values make the eruption hit harder without Worldsplitter.")
    double fallbackSmash = 6D;
    @ConfigDoc(value = "Clods thrown by the eruption at levels 1, 2 and 3.", impact = "Higher values draw a bigger burst.")
    int[] clodsByLevel = {3, 5, 7};
    @ConfigDoc(value = "Damage each other creature near the eruption takes at levels 1, 2 and 3.", impact = "Higher values make the clods hit harder.")
    double[] clodDamageByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Blocks around the eruption in which other creatures take clod damage.", impact = "Higher values widen the burst.")
    double clodRadius = 3D;
    @ConfigDoc(value = "Blocks the struck creature is thrown up.", impact = "Higher values throw it higher.")
    double liftBlocks = 2D;
    @ConfigDoc(value = "Blocks a struck player is thrown up.", impact = "Higher values throw players higher.")
    double playerLiftBlocks = 1D;
    @ConfigDoc(value = "Blocks dug for each point of axe durability.", impact = "Higher values wear the axe less.")
    int blocksPerDurability = 4;
    @ConfigDoc(value = "Tunnel columns the axe bores each tick.", impact = "Higher values bore faster.")
    int columnsPerTick = 2;
    @ConfigDoc(value = "Most blocks broken in one tick.", impact = "Lower values spread the dig over more ticks.")
    int buildBlocksPerTick = 64;
    @ConfigDoc(value = "Blocks the tunnel floor drops below the surface when the axe lands from above.", impact = "Higher values bury the tunnel deeper.")
    int surfaceDrop = 2;
    @ConfigDoc(value = "Height above a block's base at which an impact counts as landing on its top face.", impact = "Lower values treat more side hits as top hits.")
    double topFaceHeight = 0.9D;
    @ConfigDoc(value = "Smallest horizontal speed of the throw that still gives a heading.", impact = "Higher values fall back to your look sooner.")
    double minHeading = 0.001D;
    @ConfigDoc(value = "How far above or below the top of a block a creature may stand and count as standing on it.", impact = "Higher values spare more blocks under jumping creatures.")
    double standTolerance = 0.6D;
    @ConfigDoc(value = "Height above the creature's feet the eruption's line of sight aims at.", impact = "Higher values see over low cover.")
    double footLift = 0.1D;
    @ConfigDoc(value = "Spacing of the line-of-sight checks in blocks.", impact = "Lower values catch thinner cover.")
    double sightStep = 0.5D;
    @ConfigDoc(value = "Return flight speed in blocks per tick.", impact = "Higher values bring the axe home sooner.")
    double returnSpeed = 1.2D;
    @ConfigDoc(value = "Fewest ticks the return flight takes.", impact = "Higher values slow short returns.")
    int minReturnTicks = 4;
    @ConfigDoc(value = "Most ticks the return flight takes.", impact = "Lower values cap the wait on long returns.")
    int maxReturnTicks = 14;

    public Config() {
      cooldownMillisByLevel = new long[]{7_000L, 6_000L, 5_000L};
    }
  }
}
