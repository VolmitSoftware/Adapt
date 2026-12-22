package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.motion.MotionKernels;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Kinetics leading Agility, second ability: sprint-jump beside a wall and you run along it at low gravity, building
 * speed, then jump to kick off with that speed. A spear hit off the run lands at full Charge Lance speed.
 */
public final class WallRun extends PairAbility<WallRun.Config> {
  static final Id CUE = Id.adapt("kinetics/wall_run");
  /** The client kernel Adapt clients run the wall run on; KineticsDeclarations declares it. */
  public static final Id KERNEL = Id.adapt("kinetics/wall_run");
  static final Id GRAVITY_MOD = Id.adapt("pairs/wall_run_gravity");
  /** Half a player's width plus a hair, so the probe starts at the body's side. */
  private static final double HALF_WIDTH = 0.3D;
  private static final double HEAD_HEIGHT = 1.5D;
  private static final double FEET_HEIGHT = 0.1D;
  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
  private final Map<UUID, Run> runs = playerState();
  private final Map<UUID, Air> airs = playerState();
  private final Map<UUID, Integer> kernelPhase = playerState();
  private final MotionGrant kernel = MotionGrant.of(KERNEL);

  public WallRun(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_brick_wall"));
    kernel.onAct(getId(), this::acted);
    pulseOwners(() -> 1000L, kernel::hasGrants, (UUID id) -> MotionGrant.live(),
        (PlayerRef p) -> kernel.sync(p, getId(), tuning(getActiveLevel(p))));
  }

  @Override
  public void unregister() {
    for (UUID id : runs.keySet()) {
      PlayerRef p = AdaptApi.platform().host().player(id);
      if (p != null) {
        p.removeModifier(Attributes.GRAVITY, GRAVITY_MOD);
      }
    }
    kernel.clear(getId());
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().durationTicksByLevel, level) * 50L, 1), 1);
    statLore(v, "x" + Format.f(getConfig().kickMultiplier, 1), 2);
    statLore(v, Format.pc(getConfig().buildPerSecond, 0), 3);
  }

  private MotionTuning tuning(int level) {
    return new MotionTuning(level, Map.of("reach", getConfig().reach, "minSpeed", getConfig().minSpeed,
        "gravity", getConfig().gravity / Config.VANILLA_GRAVITY, "ticks", (double) byLevel(getConfig().durationTicksByLevel, Math.max(1, level)),
        "growth", getConfig().buildPerSecond, "kick", getConfig().kickMultiplier, "kickLift", getConfig().kickLift,
        "maxSink", getConfig().maxSink));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef p = e.player();
    if (getActiveLevel(p) > 0) {
      airs.put(p.uuid(), new Air(0, new HashSet<>(), false, p.isSprinting()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    UUID id = p.uuid();
    int level = getActiveLevel(p);
    if (p.isOnGround() || p.isInWater() || p.isClimbing() || p.isFlying() || level <= 0) {
      end(p);
      if (airs.remove(id) != null && kernel.granted(id)) {
        kernel.charge(p, byLevel(getConfig().runsPerAirtimeByLevel, Math.max(1, level)), 0);
      }
      return;
    }
    Run run = runs.get(id);
    if (run != null) {
      hold(p, run, level);
      return;
    }
    Air air = airs.get(id);
    if (air == null || !air.sprintJumped() || p.isSneaking() || kernel.granted(id) || e.to() == null) {
      return;
    }
    Vec3 moved = e.to().position().subtract(e.from().position()).withY(0D);
    Wall wall = wall(p, getConfig().reach);
    if (wall == null || air.runs() >= byLevel(getConfig().runsPerAirtimeByLevel, level) || air.faces().contains(wall.face())) {
      return;
    }
    Vec3 along = tangent(moved, wall.normal());
    if (along.length() >= getConfig().minSpeed) {
      fire(p, null, p.location(), false, new Start(wall, along));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Start start = context(Start.class);
    Air air = airs.get(p.uuid());
    if (start == null || air == null) {
      return Outcome.MISSED;
    }
    Set<String> faces = new HashSet<>(air.faces());
    faces.add(start.wall().face());
    airs.put(p.uuid(), new Air(air.runs() + 1, faces, air.refilled(), true));
    lance(p);
    step(p, start.wall(), false);
    if (kernel.granted(p.uuid())) {
      return Outcome.QUIET;
    }
    double speed = Math.min(getConfig().speedCap, start.along().length());
    Vec3 heading = start.along().normalize();
    if (p.hasAttribute(Attributes.GRAVITY)) {
      p.setTransientModifier(Attributes.GRAVITY, new AttributeMod(GRAVITY_MOD,
          getConfig().gravity - p.attributeBase(Attributes.GRAVITY), AttributeOperation.ADD_VALUE));
    }
    p.setVelocity(heading.multiply(speed));
    runs.put(p.uuid(), new Run(start.wall().normal(), heading, speed, AdaptApi.clock().tick(), AdaptApi.clock().tick()));
    return Outcome.QUIET;
  }

  /** Keeps the run going: ends it on sneak, time or a lost wall; tops the speed up every few ticks. */
  private void hold(PlayerRef p, Run run, int level) {
    long age = AdaptApi.clock().tick() - run.started();
    Wall wall = wall(p, getConfig().reach);
    if (p.isSneaking() || age > byLevel(getConfig().durationTicksByLevel, level) || wall == null
        || wall.normal().dot(run.normal()) < 0.9D) {
      end(p);
      return;
    }
    if (AdaptApi.clock().tick() - run.toppedUp() < getConfig().topUpTicks) {
      return;
    }
    double speed = grown(run.speed(), getConfig().buildPerSecond, getConfig().topUpTicks, getConfig().speedCap);
    double y = p.hasAttribute(Attributes.GRAVITY) ? p.velocity().y() : Math.max(p.velocity().y(), -getConfig().maxSink);
    p.setVelocity(run.heading().multiply(speed).withY(Math.min(0D, y)));
    runs.put(p.uuid(), new Run(run.normal(), run.heading(), speed, run.started(), AdaptApi.clock().tick()));
    lance(p);
    step(p, wall, false);
  }

  /** Speed after {@code ticks} of building {@code perSecond}, never past {@code cap}. */
  static double grown(double speed, double perSecond, int ticks, double cap) {
    return Math.min(cap, speed * (1D + perSecond * ticks / 20D));
  }

  /** The kick-off: diagonally away from the wall at {@code multiplier} times the run speed, never past {@code cap}. */
  static Vec3 kick(Vec3 heading, Vec3 normal, double speed, double multiplier, double cap, double lift) {
    return heading.add(normal).normalize().multiply(Math.min(cap, speed * multiplier)).withY(lift);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInputEvent e) {
    PlayerRef p = e.player();
    Run run = runs.get(p.uuid());
    if (run == null || !e.input().jump()) {
      return;
    }
    end(p);
    Vec3 kick = kick(run.heading(), run.normal(), run.speed(), getConfig().kickMultiplier, getConfig().speedCap,
        getConfig().kickLift);
    p.setVelocity(kick);
    kicked(p);
    Wall wall = wall(p, getConfig().reach * 2D);
    if (wall != null) {
      step(p, wall, true);
    }
  }

  /** The first kick-off of an airtime gives back one Air Dash charge and one wall latch; later ones nothing. */
  private void kicked(PlayerRef p) {
    lance(p);
    Air air = airs.get(p.uuid());
    if (air == null || air.refilled()) {
      return;
    }
    airs.put(p.uuid(), new Air(air.runs(), air.faces(), true, air.sprintJumped()));
    AgilityMoves.refundAirCharges(p, 1);
    AgilityWallJump wallJump = PairAbility.owned(AgilityWallJump.ID, AgilityWallJump.class);
    if (wallJump != null) {
      wallJump.refillLatch(p);
    }
  }

  /** The next spear hit, during the run or just off it, counts as a Charge Lance hit at the speed cap. */
  private void lance(PlayerRef p) {
    KineticsChargeLance.overrideSpeed(p, null, getConfig().speedCap,
        System.currentTimeMillis() + getConfig().lanceWindowMillis);
  }

  /** Adapt clients run the wall run in the kernel; the server counts runs and keeps used faces off. */
  private void acted(PlayerRef p, MotionResult result) {
    int was = kernelPhase.getOrDefault(p.uuid(), MotionKernels.IDLE);
    int now = result.state().phase();
    kernelPhase.put(p.uuid(), now);
    if (now == MotionKernels.ACTIVE && was != MotionKernels.ACTIVE) {
      Wall wall = wall(p, getConfig().reach);
      Air air = airs.computeIfAbsent(p.uuid(), (UUID id) -> new Air(0, new HashSet<>(), false, true));
      if (wall == null || air.faces().contains(wall.face())) {
        MotionLedger.port().enter(p, KERNEL, MotionKernels.IDLE, Vec3.ZERO);
        return;
      }
      fire(p, null, p.location(), false, new Start(wall, tangent(p.velocity(), wall.normal())));
    } else if (was == MotionKernels.ACTIVE && now != MotionKernels.ACTIVE && result.velocity() != null
        && result.velocity().y() > 0D) {
      kicked(p);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking()) {
      end(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef p) {
      end(p);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    forget(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    forget(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    forget(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    forget(e.player());
  }

  private void forget(PlayerRef p) {
    end(p);
    airs.remove(p.uuid());
    kernelPhase.remove(p.uuid());
  }

  private void end(PlayerRef p) {
    if (runs.remove(p.uuid()) != null) {
      p.removeModifier(Attributes.GRAVITY, GRAVITY_MOD);
    }
  }

  /** Whether the player is on a wall run now. */
  boolean running(PlayerRef p) {
    return runs.containsKey(p.uuid());
  }

  /**
   * The solid wall beside the player within {@code reach}, feet and head both: never glass, panes, barriers, blocks
   * past the world border or in unloaded chunks. Null when there is none.
   */
  static @Nullable Wall wall(PlayerRef p, double reach) {
    Loc at = p.location();
    Wall best = null;
    for (int[] side : SIDES) {
      double probe = HALF_WIDTH + reach;
      double x = at.x() + side[0] * probe;
      double z = at.z() + side[1] * probe;
      int bx = (int) Math.floor(x);
      int bz = (int) Math.floor(z);
      if (!p.world().isChunkLoaded(bx >> 4, bz >> 4) || !p.world().isInsideBorder(new Vec3(x, at.y(), z))) {
        continue;
      }
      BlockRef feet = p.world().blockAt(bx, (int) Math.floor(at.y() + FEET_HEIGHT), bz);
      BlockRef head = p.world().blockAt(bx, (int) Math.floor(at.y() + HEAD_HEIGHT), bz);
      if (!runnable(feet) || !runnable(head)) {
        continue;
      }
      double face = side[0] > 0 ? bx : side[0] < 0 ? bx + 1D : side[1] > 0 ? bz : bz + 1D;
      double edge = side[0] != 0 ? at.x() + side[0] * HALF_WIDTH : at.z() + side[1] * HALF_WIDTH;
      double distance = Math.abs(face - edge);
      if (best == null || distance < best.distance()) {
        best = new Wall(new Vec3(-side[0], 0D, -side[1]), feet, feet.x() + "," + feet.y() + "," + feet.z() + ":" + side[0]
            + "," + side[1], distance);
      }
    }
    return best;
  }

  private static boolean runnable(BlockRef block) {
    String path = block.type().path();
    return block.isSolid() && !path.endsWith("glass") && !path.endsWith("glass_pane") && !path.equals("barrier");
  }

  /** The horizontal part of {@code velocity} along the wall whose unit normal is {@code normal}. */
  static Vec3 tangent(Vec3 velocity, Vec3 normal) {
    Vec3 flat = velocity.withY(0D);
    return flat.subtract(normal.multiply(flat.dot(normal)));
  }

  /** Dust from the wall's own block where the foot pressed, or the kick-off's breeze burst. */
  private void step(PlayerRef p, Wall wall, boolean kick) {
    Loc at = p.location().add(-wall.normal().x() * HALF_WIDTH, FEET_HEIGHT, -wall.normal().z() * HALF_WIDTH);
    BlockStateRef state = wall.block().state();
    Id sound = stepSound(state.breakSound());
    FxArgs.Builder args = KineticsKit.args(this).vector("normal", wall.normal()).id("block", state.type())
        .flag("kick", kick);
    if (kick) {
      args.id("sound", sound);
    }
    cue(at, new FxCue(CUE, args.build()), kick ? FxPriority.GAMEPLAY : FxPriority.TRAIL, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> {
          fx.particle(Particles.blockCrack(state), kick ? 8 : 3, 0D, 0.1D, 0D, 0.15D, 0.05D);
          if (kick) {
            fx.particle(Particles.GUST, 1, 0D, 0.4D, 0D, 0D, 0D).sound(sound, 0.5F, 1.0F);
          }
        });
  }

  /** The step sound of the block whose break sound is {@code breakSound}: every vanilla sound group names both. */
  static Id stepSound(Id breakSound) {
    String path = breakSound.path();
    return path.endsWith(".break") ? new Id(breakSound.namespace(), path.substring(0, path.length() - 5) + "step")
        : breakSound;
  }

  /** The wall beside the player: its outward normal, the block, a key for the face, and the gap to it. */
  record Wall(Vec3 normal, BlockRef block, String face, double distance) {
  }

  /** A run in progress: the wall's normal, the heading along it, the speed, its start and its last top-up. */
  private record Run(Vec3 normal, Vec3 heading, double speed, long started, long toppedUp) {
  }

  /** One airtime: runs used, faces run, whether the kick refill is spent, and whether it began with a sprint-jump. */
  private record Air(int runs, Set<String> faces, boolean refilled, boolean sprintJumped) {
  }

  private record Start(Wall wall, Vec3 along) {
  }

  @ConfigDescription("Sprint-jump beside a wall to run along it at low gravity, building speed; jump to kick off with it. A spear hit off the run lands at full Charge Lance speed.")
  public static class Config extends PairAbility.Config {
    static final double VANILLA_GRAVITY = 0.08D;
    @ConfigDoc(value = "Longest wall run at levels 1, 2 and 3, in ticks.", impact = "Higher values run farther along a wall.")
    int[] durationTicksByLevel = {30, 50, 70};
    @ConfigDoc(value = "Wall runs per airtime at levels 1, 2 and 3.", impact = "Higher values chain more walls before landing.")
    int[] runsPerAirtimeByLevel = {2, 2, 3};
    @ConfigDoc(value = "Gravity while running, in blocks per tick squared; vanilla is 0.08.", impact = "Lower values hold you up longer; keep it above 0 so anticheats see a fall.")
    double gravity = 0.02D;
    @ConfigDoc(value = "Kick-off speed as a multiple of the run speed.", impact = "Higher values launch you faster off the wall.")
    double kickMultiplier = 1.3D;
    @ConfigDoc(value = "Upward speed of the kick-off, in blocks per tick.", impact = "Higher values kick you higher.")
    double kickLift = 0.42D;
    @ConfigDoc(value = "Share of speed gained each second of running.", impact = "Higher values build speed faster.")
    double buildPerSecond = 0.05D;
    @ConfigDoc(value = "Highest speed a run or a kick reaches, in blocks per tick.", impact = "Higher values allow faster runs.")
    double speedCap = MotionKernels.WALL_RUN_CAP;
    @ConfigDoc(value = "Least speed along the wall that starts a run, in blocks per tick.", impact = "Higher values need a faster approach.")
    double minSpeed = 0.25D;
    @ConfigDoc(value = "Farthest a wall may be from your side, in blocks.", impact = "Higher values catch walls from farther off.")
    double reach = 0.6D;
    @ConfigDoc(value = "Fastest fall while running without a gravity attribute, in blocks per tick.", impact = "Higher values sink faster on old servers.")
    double maxSink = 0.1D;
    @ConfigDoc(value = "Ticks between speed top-ups for clients without the Adapt mod.", impact = "Lower values hold speed steadier at more packets.")
    int topUpTicks = 4;
    @ConfigDoc(value = "Time a spear hit still counts at full charge after the run, in milliseconds.", impact = "Higher values give longer to land the hit.")
    long lanceWindowMillis = 1_500L;
  }
}
