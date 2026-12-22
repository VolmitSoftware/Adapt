package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismReplant;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeArea;
import art.arcane.adapt.content.golem.node.NodeCuboid;
import art.arcane.adapt.content.golem.node.NodeIndex;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.content.golem.node.NodeService;
import art.arcane.adapt.content.mutation.pairs.ActivityClock;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Golemancy leading Herbalism, first ability: a Harvester golem's harvest reaps and replants every connected ripe crop
 * of its node, and your Growth Aura, raised by a few levels, runs over the node while you are active.
 */
public final class ReapingFrames extends PairAbility<ReapingFrames.Config> {
  private static final String HARVEST = "harvest";
  private static final int STEP_TICKS = 2;

  private final Map<UUID, Loc> centers = new ConcurrentHashMap<>();
  private final Map<UUID, Integer> turns = new ConcurrentHashMap<>();
  private final HerbalismGrowthPulses pulses = new HerbalismGrowthPulses(this, new ConcurrentHashMap<>(),
      new HerbalismGrowthPulses.Planner() {
        @Override
        public HerbalismGrowthPulses.Pulse plan(PlayerRef player, int level) {
          return nodePulse(player, level);
        }

        @Override
        public boolean grows(PlayerRef player, Id block) {
          return !AdaptApi.settings().isGrowthBlacklisted(block);
        }

        @Override
        public Loc center(PlayerRef player) {
          return centers.getOrDefault(player.uuid(), player.location());
        }

        @Override
        public int foodFloor(PlayerRef player) {
          HerbalismGrowthAura aura = owned(HerbalismGrowthAura.ID, HerbalismGrowthAura.class);
          return aura == null ? 10 : aura.foodFloor(player);
        }
      }, (PlayerRef player, int grown) -> {
      });

  public ReapingFrames(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_hoe"));
    setInterval(10);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().sweepCapByLevel, level), 1);
    statLore(v, "+" + byLevel(getConfig().auraBonusLevels, level), 2);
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
  public boolean hasTickDemand() {
    return super.hasTickDemand() || pulses.hasDemand();
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    pulses.tick();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pulses.forget(e.player().uuid());
    centers.remove(e.player().uuid());
    turns.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    if (!HARVEST.equals(e.task().type()) || !Golems.runs(e.golem(), GolemCoreType.HARVESTER) || getActiveLevel(e.owner()) <= 0) {
      return;
    }
    BlockRef worked = GolemWork.target(e.golem(), e.task());
    if (worked != null) {
      fire(e.owner(), null, worked.center(), false, new Sweep(e.golem(), e.task(), worked));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Sweep sweep = context(Sweep.class);
    if (sweep == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    List<BlockRef> ripe = ripeAround(owner, sweep, byLevel(getConfig().sweepCapByLevel, use.level()));
    if (ripe.isEmpty()) {
      return Outcome.MISSED;
    }
    reap(owner, sweep, ripe);
    return Outcome.QUIET;
  }

  /** Every connected ripe crop of the sweep's node the owner may break, nearest the worked crop first, at most {@code cap}. */
  private List<BlockRef> ripeAround(PlayerRef owner, Sweep sweep, int cap) {
    NodeRecord record = sweep.task().node().flatMap(this::record).orElse(null);
    NodeKey key = sweep.task().node().orElse(null);
    NodeCuboid area = record == null ? null : NodeArea.area(record);
    int reach = getConfig().reachBlocks;
    BlockRef origin = sweep.worked();
    List<BlockRef> ripe = new ArrayList<>();
    Set<Long> seen = new HashSet<>();
    Queue<BlockRef> queue = new ArrayDeque<>();
    queue.add(origin);
    seen.add(pack(origin));
    while (!queue.isEmpty() && ripe.size() < cap) {
      BlockRef at = queue.poll();
      for (int dx = -1; dx <= 1; dx++) {
        for (int dz = -1; dz <= 1; dz++) {
          for (int dy = -1; dy <= 1; dy++) {
            BlockRef near = at.relative(dx, dy, dz);
            if (Math.abs(near.x() - origin.x()) > reach || Math.abs(near.z() - origin.z()) > reach
                || !seen.add(pack(near)) || !near.world().isChunkLoaded(near.x() >> 4, near.z() >> 4)
                || !HerbalismHarvest.isMature(near) || !inside(key, area, near) || !canBlockBreak(owner, near.location())) {
              continue;
            }
            ripe.add(near);
            queue.add(near);
            if (ripe.size() >= cap) {
              return ripe;
            }
          }
        }
      }
    }
    return ripe;
  }

  private Optional<NodeRecord> record(NodeKey key) {
    return GolemancyRuntime.nodes().flatMap((NodeService service) -> service.node(key));
  }

  private static boolean inside(@Nullable NodeKey key, @Nullable NodeCuboid area, BlockRef block) {
    return key == null || area == null || NodeArea.covers(key, area, block.x(), block.y(), block.z());
  }

  private static long pack(BlockRef block) {
    return ((long) block.x() & 0x3FFFFFFL) << 38 | ((long) block.z() & 0x3FFFFFFL) << 12 | ((long) block.y() & 0xFFFL);
  }

  /** Reaps the crops a few at a time and hands the whole haul to the golem's home chest once the last one is down. */
  private void reap(PlayerRef owner, Sweep sweep, List<BlockRef> ripe) {
    List<ItemRef> haul = new ArrayList<>();
    AtomicInteger left = new AtomicInteger(ripe.size());
    AtomicInteger reaped = new AtomicInteger();
    int perStep = Math.max(1, getConfig().cropsPerStep);
    for (int index = 0; index < ripe.size(); index++) {
      BlockRef crop = ripe.get(index);
      Runnable one = () -> {
        List<ItemRef> drops = harvest(owner, crop);
        if (drops != null) {
          reaped.incrementAndGet();
          synchronized (haul) {
            haul.addAll(drops);
          }
        }
        if (left.decrementAndGet() == 0) {
          finish(owner, sweep, haul, reaped.get());
        }
      };
      long delay = (long) (index / perStep) * STEP_TICKS;
      if (!AdaptApi.scheduler().runAt(crop.location(), one, delay)) {
        one.run();
      }
    }
  }

  /** Breaks the ripe crop, keeps one seed to replant it at age 0 and returns the rest; null when it was not reaped. */
  private @Nullable List<ItemRef> harvest(PlayerRef owner, BlockRef crop) {
    if (!HerbalismHarvest.isMature(crop) || !canBlockBreak(owner, crop.location())) {
      return null;
    }
    BlockStateRef state = crop.state();
    List<ItemRef> drops = new ArrayList<>(crop.drops(AdaptApi.platform().host().items().empty(), owner));
    boolean seeded = false;
    for (ItemRef drop : drops) {
      if (drop.type().equals(state.placementItem()) && drop.amount() > 0) {
        drop.setAmount(drop.amount() - 1);
        seeded = true;
        break;
      }
    }
    if (seeded && canBlockPlace(owner, crop.location())) {
      crop.setState(state.with("age", "0"), true);
    } else {
      crop.setType(HerbalismReplant.AIR, true);
      seeded = false;
    }
    HerbalismReplant.harvestFx(this, owner, crop, state.type(), seeded);
    drops.removeIf((ItemRef drop) -> !ItemKinds.isItem(drop) || drop.amount() <= 0);
    return drops;
  }

  private void finish(PlayerRef owner, Sweep sweep, List<ItemRef> haul, int reaped) {
    MobRef body = sweep.golem().entity();
    Runnable deliver = () -> {
      GolemWork.deliver(sweep.golem(), haul);
      wave(owner, sweep.worked(), reaped);
    };
    if (!AdaptApi.scheduler().runEntity(body, deliver)) {
      deliver.run();
    }
  }

  private void wave(PlayerRef owner, BlockRef origin, int reaped) {
    Loc at = origin.center();
    double reach = Math.min(getConfig().waveReach, Math.max(2D, Math.sqrt(reaped) * 1.4D));
    cue(at, new FxCue(GolemancyDeclarations.CUE_REAPING_FRAMES, FxArgs.builder().number("reach", reach)
            .integer("crops", reaped).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx.particle(Particles.HAPPY_VILLAGER, Math.min(16, reaped), 0D, 0.3D, 0D, reach * 0.4D, 0D)
            .sound(Sounds.BLOCK_CROP_BREAK, 0.5F, 0.9F));
  }

  /** The pulse for the owner's next active Harvester node, or an empty one when none is running. */
  private HerbalismGrowthPulses.Pulse nodePulse(PlayerRef player, int level) {
    HerbalismGrowthPulses.Pulse none = new HerbalismGrowthPulses.Pulse(0D, 0, 0D, 0D, false);
    HerbalismGrowthAura aura = owned(HerbalismGrowthAura.ID, HerbalismGrowthAura.class);
    if (aura == null || !ActivityClock.active(player, getConfig().idleLimitMillis) || player.foodLevel() <= aura.foodFloor(player)) {
      return none;
    }
    List<Node> nodes = nodes(player);
    if (nodes.isEmpty()) {
      return none;
    }
    Node node = nodes.get(Math.floorMod(turns.merge(player.uuid(), 1, Integer::sum), nodes.size()));
    centers.put(player.uuid(), node.center());
    int effective = Golems.level(HerbalismGrowthAura.ID, player) + byLevel(getConfig().auraBonusLevels, level);
    HerbalismGrowthPulses.Pulse own = aura.planAt(player, node.center(), effective);
    return new HerbalismGrowthPulses.Pulse(node.radius(), HerbalismGrowthPulses.sampleCountForRadius(node.radius()),
        own.strength(), 0D, own.surfaceOnly());
  }

  /** The owner's loaded Harvester nodes in the owner's world. */
  private List<Node> nodes(PlayerRef player) {
    NodeService service = GolemancyRuntime.nodes().orElse(null);
    WorldRef world = player.world();
    if (service == null || world == null) {
      return List.of();
    }
    Loc here = player.location();
    NodeIndex index = service.index();
    List<Node> nodes = new ArrayList<>();
    for (NodeIndex.Entry entry : index.near(world.uid(), here.x(), here.y(), here.z(), getConfig().nodeReach)) {
      NodeRecord record = entry.record();
      if (record.type() != NodeType.HARVEST || !player.uuid().equals(record.owner())) {
        continue;
      }
      NodeCuboid area = NodeArea.area(record);
      int[] base = NodeArea.center(entry.key());
      double x = base[0] + (area.minX() + area.maxX()) / 2D + 0.5D;
      double y = base[1] + (area.minY() + area.maxY()) / 2D;
      double z = base[2] + (area.minZ() + area.maxZ()) / 2D + 0.5D;
      if (world.isChunkLoaded((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4)) {
        nodes.add(new Node(new Loc(world, x, y, z), Math.max(area.spanX(), area.spanZ()) / 2D + 0.5D));
      }
    }
    nodes.sort(Comparator.comparingDouble((Node node) -> node.center().distanceSquared(here)));
    return nodes;
  }

  private record Node(Loc center, double radius) {
  }

  private record Sweep(GolemHandle golem, GolemTask task, BlockRef worked) {
  }

  @ConfigDescription("A Harvester golem's harvest reaps and replants every connected ripe crop of its node, and your Growth Aura runs over the node while you are active.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most connected ripe crops one harvest reaps and replants at levels 1, 2 and 3.", impact = "Higher values clear bigger fields per harvest.")
    int[] sweepCapByLevel = {32, 64, 128};
    @ConfigDoc(value = "Growth Aura levels added over your own for the node aura at levels 1, 2 and 3.", impact = "Higher values grow node crops faster.")
    int[] auraBonusLevels = {1, 2, 3};
    @ConfigDoc(value = "Milliseconds after your last action (a block broken or placed, an attack, an interaction, chat or a command) the node aura keeps running.", impact = "Higher values keep the aura running longer while you stand idle.")
    long idleLimitMillis = 120_000L;
    @ConfigDoc(value = "Blocks from the worked crop a sweep may reach.", impact = "Higher values let a sweep cross bigger fields.")
    int reachBlocks = 24;
    @ConfigDoc(value = "Crops reaped each two ticks of a sweep.", impact = "Higher values finish a sweep sooner but cost more in one tick.")
    int cropsPerStep = 12;
    @ConfigDoc(value = "Blocks from you within which a Harvester node carries the aura.", impact = "Higher values keep farther nodes growing.")
    double nodeReach = 128D;
    @ConfigDoc(value = "Most blocks the green wave of a sweep spreads.", impact = "Higher values draw a wider wave.")
    double waveReach = 14D;
  }
}
