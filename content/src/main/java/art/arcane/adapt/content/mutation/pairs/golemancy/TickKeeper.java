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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.chronos.ChronosAccelerate;
import art.arcane.adapt.content.adaptation.chronos.ChronosAura;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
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
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import art.arcane.adapt.platform.world.FurnaceRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Chronos, first ability: every golem in Work mode runs its node's whole work area in fast time while
 * its owner is online, in range and active. Crops, saplings, furnaces, smokers, blast furnaces and brewing stands in the
 * area tick faster; where the owner's own Accelerate aura already runs a block faster, the higher speed applies.
 */
public final class TickKeeper extends PairAbility<TickKeeper.Config> {
  private static final int PULSE_TICKS = 20;
  private static final String SAPLING_SUFFIX = "_sapling";

  public TickKeeper(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("repeater"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedByLevel, level), 0) + "x", 1);
    statLore(v, Format.f(getConfig().ownerRange, 0), 2);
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
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    if (!ActivityClock.active(owner, getConfig().idleLimitMillis)) {
      return Outcome.MISSED;
    }
    NodeService service = GolemancyRuntime.nodes().orElse(null);
    if (service == null) {
      return Outcome.MISSED;
    }
    double speed = byLevel(getConfig().speedByLevel, use.level());
    ChronosAccelerate accelerate = owned(ChronosAccelerate.ID, ChronosAccelerate.class);
    accelerate = accelerate != null && accelerate.isEnabled() ? accelerate : null;
    Loc here = owner.location();
    Set<NodeKey> done = new HashSet<>();
    int advanced = 0;
    for (GolemHandle golem : Golems.near(owner.uuid(), here, getConfig().ownerRange,
        (GolemHandle h) -> h.state().mode() == GolemMode.WORK)) {
      Loc at = golem.entity().location();
      for (NodeIndex.Entry node : nodesOf(service.index(), owner, at)) {
        if (done.add(node.key())) {
          int count = sweep(owner, accelerate, node, speed);
          advanced += count;
          if (count > 0) {
            show(owner, golem.entity(), node, speed);
          }
        }
      }
    }
    return advanced > 0 ? Outcome.QUIET : Outcome.MISSED;
  }

  /**
   * The owner's work nodes whose area, grown by the margin, holds the golem; when it stands in none, the nearest work
   * node within reach.
   */
  private List<NodeIndex.Entry> nodesOf(NodeIndex index, PlayerRef owner, Loc golem) {
    List<NodeIndex.Entry> inside = new ArrayList<>();
    NodeIndex.Entry nearest = null;
    double best = Double.MAX_VALUE;
    int margin = getConfig().areaMargin;
    for (NodeIndex.Entry entry : index.near(golem.world().uid(), golem.x(), golem.y(), golem.z(), getConfig().nodeReach)) {
      NodeRecord record = entry.record();
      if (!owner.uuid().equals(record.owner()) || record.type() == NodeType.GUARD) {
        continue;
      }
      NodeCuboid area = NodeArea.area(record);
      NodeCuboid grown = new NodeCuboid(area.minX() - margin, area.minY() - margin, area.minZ() - margin,
          area.maxX() + margin, area.maxY() + margin, area.maxZ() + margin);
      if (NodeArea.covers(entry.key(), grown, golem.x(), golem.y(), golem.z())) {
        inside.add(entry);
      }
      double distance = entry.key().distanceSquared(golem.x(), golem.y(), golem.z());
      if (distance < best) {
        best = distance;
        nearest = entry;
      }
    }
    if (inside.isEmpty() && nearest != null) {
      inside.add(nearest);
    }
    return inside;
  }

  /** Speeds up to a fixed number of blocks of the node's area, every block when the area is that small; returns how many moved. */
  private int sweep(PlayerRef owner, ChronosAccelerate accelerate, NodeIndex.Entry node, double speed) {
    WorldRef world = AdaptApi.platform().host().world(node.key().world());
    if (world == null) {
      return 0;
    }
    NodeCuboid area = NodeArea.area(node.record());
    int volume = area.volume();
    int budget = Math.max(1, getConfig().ticksPerNodePerSecond);
    boolean all = volume <= budget;
    int visits = all ? volume : budget;
    double weight = all ? 1D : volume / (double) budget;
    int advanced = 0;
    for (int visit = 0; visit < visits; visit++) {
      int index = all ? visit : ThreadLocalRandom.current().nextInt(volume);
      int[] pos = NodeArea.position(node.key(), area, index);
      if (pos[1] < world.minHeight() || pos[1] >= world.maxHeight() || !world.isChunkLoaded(pos[0] >> 4, pos[2] >> 4)
          || !AdaptApi.scheduler().owns(world, pos[0] >> 4, pos[2] >> 4)) {
        continue;
      }
      if (speedUp(owner, accelerate, world.blockAt(pos[0], pos[1], pos[2]), speed, weight)) {
        advanced++;
      }
    }
    return advanced;
  }

  private boolean speedUp(PlayerRef owner, ChronosAccelerate accelerate, BlockRef block, double speed, double weight) {
    Id type = block.type();
    boolean furnace = ChronosAccelerate.FURNACE_TYPES.contains(type);
    boolean stand = ChronosAccelerate.BREWING_STAND.equals(type);
    boolean crop = !furnace && !stand && ChronosAura.growable(block);
    boolean sapling = !crop && type.path().endsWith(SAPLING_SUFFIX);
    if (!furnace && !stand && !crop && !sapling) {
      return false;
    }
    double own = accelerate == null ? 1D : accelerate.speedAt(owner, block);
    if (own >= speed || !canSpeedUp(owner, block, furnace || stand)) {
      return false;
    }
    if (TimePort.current().accelerate(block, speed, getConfig().holdTicks)) {
      if (crop || sapling) {
        XpProvenance.recordBonemeal(block);
      }
      return true;
    }
    double extra = (speed - 1D) * weight;
    if (furnace) {
      FurnaceRef station = block.furnace().orElse(null);
      return station != null
          && ChronosAura.advanceFurnace(this, owner, block, station, (int) Math.round(extra * PULSE_TICKS));
    }
    if (stand) {
      BrewingStandRef station = block.brewingStand().orElse(null);
      return station != null
          && ChronosAura.advanceBrewingStand(this, owner, block, station, (int) Math.round(extra * PULSE_TICKS));
    }
    return crop && ThreadLocalRandom.current().nextDouble() < Math.min(1D, getConfig().cropChancePerSecond * extra)
        && GolemWork.grow(this, owner, block);
  }

  private boolean canSpeedUp(PlayerRef owner, BlockRef block, boolean container) {
    Loc at = block.location();
    return canInteract(owner, at) && (!container || canAccessChest(owner, at));
  }

  private void show(PlayerRef owner, MobRef golem, NodeIndex.Entry node, double speed) {
    NodeCuboid area = NodeArea.area(node.record());
    int[] center = NodeArea.center(node.key());
    Loc at = golem.location();
    Vec3 offset = new Vec3(center[0] + 0.5D - at.x(), 0D, center[2] + 0.5D - at.z());
    double reach = Math.max(Math.max(area.spanX(), area.spanZ()) / 2D, 1D);
    cue(at, new FxCue(GolemancyDeclarations.CUE_TICK_KEEPER, FxArgs.builder().vector("center", offset)
            .number("radius", reach).number("speed", speed).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.8F), 3, offset.x(), 0.6D, offset.z(), reach * 0.5D, 0D)
            .sound(Id.minecraft("block.comparator.click"), 0.08F, 1.6F));
  }

  @ConfigDescription("Golems in Work mode run their node's whole work area in fast time while you are near and active.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tick speed of crops, saplings, furnaces, smokers, blast furnaces and brewing stands in a working golem's node area at levels 1, 2 and 3.", impact = "Higher values grow and cook faster.")
    double[] speedByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Blocks from you within which a golem's work area is sped up.", impact = "Higher values reach golems farther away.")
    double ownerRange = 128D;
    @ConfigDoc(value = "Milliseconds after your last block break or placement, attack, interaction, view turn, chat line or command the speed-up keeps running.", impact = "Higher values keep it running longer while you stand idle.")
    long idleLimitMillis = 120_000L;
    @ConfigDoc(value = "Most blocks of one node area sped up or checked per second; a larger area is sampled.", impact = "Higher values speed up more of a big area at more server cost.")
    int ticksPerNodePerSecond = 48;
    @ConfigDoc(value = "Ticks a sped-up block keeps its speed before the next sample.", impact = "Higher values keep sampled blocks fast between samples.")
    int holdTicks = 100;
    @ConfigDoc(value = "Blocks a golem may stand outside its node's area and still count as working it.", impact = "Higher values count golems that walk further from the node.")
    int areaMargin = 3;
    @ConfigDoc(value = "Blocks from a golem within which its nearest work node is found when it stands in none.", impact = "Higher values find nodes farther from the golem.")
    double nodeReach = 24D;
    @ConfigDoc(value = "Chance per second that a crop gains a growth stage for each extra multiple of speed, on servers where blocks cannot be sped up directly.", impact = "Higher values grow crops faster there.")
    double cropChancePerSecond = 0.004D;
  }
}
