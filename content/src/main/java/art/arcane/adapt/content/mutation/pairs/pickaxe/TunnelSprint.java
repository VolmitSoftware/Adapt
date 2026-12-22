package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.agility.AgilityWindUp;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeDeepCore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RecentStep;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Agility, second ability: sprinting into natural rock with a pickaxe breaks a 1 by 2 tunnel ahead
 * of you at a capped rate, so you run on through it. A server token bucket meters the rate; deepslate and tuff cost
 * double and hold your run speed to what the rate clears. Placed blocks, obsidian and anything touching a fluid end
 * the run.
 */
public final class TunnelSprint extends PairAbility<TunnelSprint.Config> {
  private static final String SLOT_HOLD = "tunnel-sprint-hold";
  private static final Id TUFF = Id.minecraft("tuff");
  private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};
  private final Map<UUID, Run> runs = new ConcurrentHashMap<>();
  private final Map<UUID, PlayerInput> inputs = new ConcurrentHashMap<>();
  private final RecentStep steps = new RecentStep(new ConcurrentHashMap<>());

  public TunnelSprint(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    requires(AgilityWindUp.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerSecondByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInputEvent e) {
    inputs.put(e.player().uuid(), e.input());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    steps.record(e);
    PlayerRef player = e.player();
    if (runs.containsKey(player.uuid()) || !player.isSprinting() || !usable(player)) {
      return;
    }
    BlockFace heading = heading(player);
    BlockRef feet = player.world().blockAt(player.location());
    for (int ahead = 1; ahead <= lookahead(player); ahead++) {
      BlockRef cell = feet.relative(heading.dx() * ahead, 0, heading.dz() * ahead);
      if (rock(cell) || rock(cell.relative(0, 1, 0))) {
        fire(player, null, cell.center(), false);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    PlayerRef player = e.player();
    inputs.remove(player.uuid());
    Run run = runs.get(player.uuid());
    if (run != null) {
      end(player, run);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Run run = new Run(use.level(), graceTicks());
    if (runs.putIfAbsent(player.uuid(), run) != null) {
      return Outcome.MISSED;
    }
    run.task = AdaptApi.scheduler().repeatEntity(player, () -> step(player, run), 1L, 1L,
        () -> runs.remove(player.uuid(), run));
    if (run.task == null) {
      runs.remove(player.uuid(), run);
      return Outcome.MISSED;
    }
    return Outcome.QUIET;
  }

  private void step(PlayerRef player, Run run) {
    run.tick++;
    if (!player.isOnline() || !usable(player)) {
      end(player, run);
      return;
    }
    boolean forward = forwardHeld(player);
    if (forward) {
      run.until = run.tick + graceTicks();
      if (!player.isSprinting()) {
        player.setSprinting(true);
      }
    }
    if (run.tick > run.until || run.tick - run.lastRock > graceTicks()) {
      end(player, run);
      return;
    }
    double rate = rate(player, run.level);
    run.tokens = Math.min(Math.max(getConfig().maxBlocksPerTick, rate / 20D * getConfig().bucketTicks),
        run.tokens + rate / 20D);
    if (!cut(player, run)) {
      end(player, run);
    }
  }

  /** Breaks what the bucket allows of the columns ahead; false when something ahead ends the run. */
  private boolean cut(PlayerRef player, Run run) {
    BlockFace heading = heading(player);
    BlockRef feet = player.world().blockAt(player.location());
    ItemRef pick = player.inventory().mainHand();
    int broken = 0;
    BlockRef first = null;
    BlockStateRef firstState = null;
    int heaviest = 1;
    for (int ahead = 1; ahead <= lookahead(player); ahead++) {
      for (int up = 0; up <= 1; up++) {
        BlockRef cell = feet.relative(heading.dx() * ahead, up, heading.dz() * ahead);
        if (cell.isPassable() && !cell.isLiquid()) {
          continue;
        }
        if (!rock(cell) || nearFluid(cell) || !canBlockBreak(player, cell.location())) {
          hold(player, run, heaviest);
          spray(player, first, firstState, broken, heading);
          return false;
        }
        run.lastRock = run.tick;
        int weight = weight(cell);
        heaviest = Math.max(heaviest, ahead == 1 ? weight : 1);
        if (broken >= getConfig().maxBlocksPerTick || run.tokens < weight) {
          hold(player, run, heaviest);
          spray(player, first, firstState, broken, heading);
          return true;
        }
        if (!BonusBreaks.canCharge(pick, weight)) {
          return false;
        }
        if (PickaxeVein.isOre(cell.type())) {
          glowVein(player, cell);
        }
        BlockStateRef state = cell.state();
        if (!BonusBreaks.breakBlock(player, cell, weight)) {
          return false;
        }
        run.tokens -= weight;
        broken++;
        if (first == null) {
          first = cell;
          firstState = state;
        }
        player.setExhaustion(player.exhaustion() + (float) getConfig().miningExhaustion);
      }
    }
    hold(player, run, heaviest);
    spray(player, first, firstState, broken, heading);
    return true;
  }

  /** Slows the runner to what the bucket clears while heavy rock is right ahead; lifts it otherwise. */
  private void hold(PlayerRef player, Run run, int weight) {
    boolean heavy = weight > 1;
    if (heavy == run.held || !player.hasAttribute(Attributes.MOVEMENT_SPEED)) {
      return;
    }
    run.held = heavy;
    if (!heavy) {
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT_HOLD, Attributes.MOVEMENT_SPEED);
      return;
    }
    AdaptAttributeService.get().apply(player, getId().toString(), SLOT_HOLD, Attributes.MOVEMENT_SPEED,
        speedHold(rate(player, run.level), weight, getConfig().sprintBlocksPerSecond),
        AttributeOperation.ADD_MULTIPLIED_TOTAL);
  }

  /** The speed share that holds a sprint to the tunnel the rate clears through rock of {@code weight}; 0 or below. */
  static double speedHold(double blocksPerSecond, int weight, double sprintBlocksPerSecond) {
    double cleared = blocksPerSecond / (2D * Math.max(1, weight));
    return Math.min(0D, cleared / sprintBlocksPerSecond - 1D);
  }

  private void glowVein(PlayerRef player, BlockRef ore) {
    int ticks = getConfig().veinGlowTicks;
    for (BlockRef sibling : PickaxeVein.siblings(this, player, ore, getConfig().veinGlowRadius, getConfig().veinGlowMax)) {
      if (!sibling.equals(ore) && !Mutations.farmed(sibling)) {
        PickaxeQuarrySense.showOre(this, player, sibling.location(), sibling.type(), SkillMaterial.PICKAXE.accent(), ticks);
      }
    }
  }

  /** The break spray at the first block broken this tick, drawn in that block's material from before it broke. */
  private void spray(PlayerRef player, BlockRef first, BlockStateRef state, int broken, BlockFace heading) {
    if (first == null || state == null || broken <= 0) {
      return;
    }
    Vec3 direction = new Vec3(heading.dx(), 0D, heading.dz());
    float pitch = (float) Math.min(1.6D, 1.0D + 0.1D * broken);
    cue(first.center(), new FxCue(PickaxesDeclarations.CUE_TUNNEL_SPRINT, FxArgs.builder().id("block", state.type())
            .vector("direction", direction).integer("count", broken).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(state), 4 * broken, 0D, 0D, 0D, 0.3D, 0.05D)
            .sound(Sounds.BLOCK_STONE_BREAK, 0.6F, pitch));
  }

  private void end(PlayerRef player, Run run) {
    runs.remove(player.uuid(), run);
    if (run.task != null) {
      run.task.cancel();
    }
    AdaptAttributeService.get().remove(player, getId().toString(), SLOT_HOLD, Attributes.MOVEMENT_SPEED);
  }

  /** The break rate in blocks a second, raised by Slipstream's running bonus up to the configured share. */
  private double rate(PlayerRef player, int level) {
    double rate = byLevel(getConfig().blocksPerSecondByLevel, level);
    Slipstream stream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    double bonus = stream == null || stream.getActiveLevel(player) <= 0 ? 0D : stream.runBonus(player);
    return boostedRate(rate, bonus, getConfig().slipstreamCapShare);
  }

  /** {@code rate} raised by a running {@code bonus} share, never by more than {@code capShare} of itself. */
  static double boostedRate(double rate, double bonus, double capShare) {
    return rate * (1D + Math.max(0D, Math.min(capShare, bonus)));
  }

  /** Columns broken ahead: the base plus one per 100 ms of the player's ping, up to the cap. */
  int lookahead(PlayerRef player) {
    return lookahead(player.pingMillis(), getConfig().lookaheadBase, getConfig().lookaheadMax);
  }

  static int lookahead(int pingMillis, int base, int max) {
    return Math.min(max, base + Math.max(0, pingMillis) / 100);
  }

  private int graceTicks() {
    return (int) Math.max(1L, getConfig().graceMillis / 50L);
  }

  /** Forward held: the client's keys where the platform sends them, else a recent step along the heading. */
  private boolean forwardHeld(PlayerRef player) {
    PlayerInput input = inputs.get(player.uuid());
    if (input != null) {
      return input.forward();
    }
    BlockFace heading = heading(player);
    Vec3 step = steps.step(player);
    return step.x() * heading.dx() + step.z() * heading.dz() > getConfig().forwardStep;
  }

  private boolean usable(PlayerRef player) {
    return ItemKinds.isPickaxe(player.inventory().mainHand()) && getActiveLevel(player) > 0;
  }

  /** The cardinal the player runs along: their last step, else their look. */
  private BlockFace heading(PlayerRef player) {
    Vec3 step = steps.step(player);
    Vec3 along = step.lengthSquared() > 1.0E-6D ? step : player.location().direction();
    if (Math.abs(along.x()) > Math.abs(along.z())) {
      return along.x() > 0D ? BlockFace.EAST : BlockFace.WEST;
    }
    return along.z() > 0D ? BlockFace.SOUTH : BlockFace.NORTH;
  }

  static boolean rock(BlockRef block) {
    return PickaxeSignals.NATURAL_ROCK.contains(block.type()) && !Mutations.farmed(block);
  }

  /** Deepslate and tuff cost the configured weight against the rate; other rock costs 1. */
  private int weight(BlockRef block) {
    return heavy(block.type()) ? Math.max(1, getConfig().deepslateWeight) : 1;
  }

  static boolean heavy(Id type) {
    return PickaxeDeepCore.DEEPSLATE_BLOCKS.contains(type) || type.path().startsWith("deepslate") || TUFF.equals(type);
  }

  /** A block that is a fluid or touches one, source or flowing: breaking it could let water or lava in. */
  static boolean nearFluid(BlockRef block) {
    if (block.isLiquid()) {
      return true;
    }
    for (BlockFace side : SIDES) {
      if (block.relative(side).isLiquid()) {
        return true;
      }
    }
    return false;
  }

  static final class Run {
    final int level;
    int tick;
    int until;
    int lastRock;
    double tokens;
    boolean held;
    TaskHandle task;

    Run(int level, int grace) {
      this.level = level;
      this.until = grace;
    }
  }

  @ConfigDescription("Sprinting into natural rock with a pickaxe breaks a 1 by 2 tunnel ahead of you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks broken per second at levels 1, 2 and 3; a tunnel column is 2 blocks.", impact = "Higher values cut faster tunnels.")
    double[] blocksPerSecondByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Break cost of a deepslate or tuff block against the rate.", impact = "Higher values slow runs through deepslate.")
    int deepslateWeight = 2;
    @ConfigDoc(value = "Columns broken ahead of you before your ping is counted.", impact = "Higher values open the face earlier.")
    int lookaheadBase = 2;
    @ConfigDoc(value = "Most columns broken ahead, counting ping.", impact = "Higher values cover laggier players.")
    int lookaheadMax = 4;
    @ConfigDoc(value = "Milliseconds the run lasts after you stop pressing forward or lose sprint.", impact = "Higher values forgive longer bumps.")
    long graceMillis = 750L;
    @ConfigDoc(value = "Most of Slipstream's running bonus that raises the rate, as a share.", impact = "Higher values let Slipstream speed up the run more.")
    double slipstreamCapShare = 0.5D;
    @ConfigDoc(value = "Most blocks broken in one tick.", impact = "Higher values allow bigger bursts.")
    int maxBlocksPerTick = 3;
    @ConfigDoc(value = "Ticks of rate the bucket can bank.", impact = "Higher values allow a faster start into the face.")
    double bucketTicks = 5D;
    @ConfigDoc(value = "Sprint speed in blocks per second that the deepslate hold is measured against.", impact = "Higher values slow you more in deepslate.")
    double sprintBlocksPerSecond = 5.6D;
    @ConfigDoc(value = "Exhaustion each broken block costs, as vanilla mining does.", impact = "Higher values make you hungry faster.")
    double miningExhaustion = 0.005D;
    @ConfigDoc(value = "Smallest step along your heading, in blocks per move, that counts as pressing forward where keys are not sent.", impact = "Higher values need a firmer run.")
    double forwardStep = 0.05D;
    @ConfigDoc(value = "Ticks the rest of a path ore's vein glows for you.", impact = "Higher values give more time to come back for it.")
    int veinGlowTicks = 200;
    @ConfigDoc(value = "Blocks around a path ore searched for the rest of its vein.", impact = "Higher values show bigger veins.")
    int veinGlowRadius = 4;
    @ConfigDoc(value = "Most vein blocks shown for one path ore.", impact = "Higher values show bigger veins.")
    int veinGlowMax = 24;
  }
}
