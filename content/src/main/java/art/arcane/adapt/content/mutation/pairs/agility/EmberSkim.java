package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.world.Surface;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Nether, first ability: a slide that runs into lava skims across its surface without burning you, and
 * an air dash that would come down in lava carries you on to the nearest solid edge.
 */
public final class EmberSkim extends PairAbility<EmberSkim.Config> {
  private static final Id CUE = Id.adapt("agility/ember_wake");
  private static final Id CUE_RESCUE = Id.adapt("agility/ember_rescue");
  private static final Id LAVA = Id.minecraft("lava");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);
  private final Map<UUID, Long> skimmingUntil = playerState();

  public EmberSkim(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().skimBlocksByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().edgeBlocksByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    slides.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    slides.after(e);
  }

  private boolean watchesSlide(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onSlide(PlayerRef player) {
      new Skim(player, byLevel(getConfig().skimBlocksByLevel, getActiveLevel(player))).step();
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  private boolean watchesDash(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onDash(PlayerRef player) {
    watchLanding(player, getConfig().dashWatchTicks);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!skimmingUntil.isEmpty() && e.entity() instanceof PlayerRef player
        && (e.cause() == DamageCause.LAVA || e.cause() == DamageCause.FIRE || e.cause() == DamageCause.FIRE_TICK)
        && AgilityMoves.now() <= skimmingUntil.getOrDefault(player.uuid(), Long.MIN_VALUE)) {
      e.setCancelled(true);
      player.setFireTicks(0);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 edge = edge(player, byLevel(getConfig().edgeBlocksByLevel, use.level()));
    if (edge == null) {
      return Outcome.MISSED;
    }
    Vec3 toward = edge.subtract(player.location().position()).withY(0D);
    double distance = toward.length();
    if (distance <= 1.0E-3D) {
      return Outcome.MISSED;
    }
    double speed = Math.min(getConfig().maxCarrySpeed, distance * 0.12D + 0.2D);
    Vec3 push = toward.normalize().multiply(speed);
    MotionPush.velocity(player, new Vec3(push.x(), Math.max(player.velocity().y(), 0D) + getConfig().carryLift, push.z()));
    skimmingUntil.put(player.uuid(), AgilityMoves.now() + 20L);
    cue(player.location(), new FxCue(CUE_RESCUE, FxArgs.builder().id("ability", getId()).number("dx", push.x())
        .number("dz", push.z()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      Loc at = player.location().add(0D, 0.05D, 0D);
      Looks.tetherRig(this, at, at.add(push.x() * 1.2D, 0D, push.z() * 1.2D), 10, Rgb.of(0xFF8A3A), FxKind.AESTHETIC, player);
      fx.particle(Particles.FLAME, 3, 0, 0.1D, 0, 0.15D, 0.02D).sound(Sounds.ENTITY_BLAZE_SHOOT, 0.4F, 1.4F);
    });
    return Outcome.INSTANT;
  }

  /** Looks each tick after a dash for a fall into lava, and carries the player to an edge when one comes. */
  private void watchLanding(PlayerRef player, int ticksLeft) {
    if (!player.isOnline() || player.isOnGround() || ticksLeft <= 0) {
      return;
    }
    if (player.velocity().y() < 0D && lavaBelow(player)) {
      fire(player, null, player.location(), false);
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> watchLanding(player, ticksLeft - 1), 1L);
  }

  private boolean lavaBelow(PlayerRef player) {
    BlockRef at = player.world().blockAt(player.location());
    for (int depth = 0; depth <= getConfig().lavaDepth; depth++) {
      BlockRef below = at.relative(0, -depth, 0);
      if (LAVA.equals(below.type())) {
        return true;
      }
      if (below.isSolid()) {
        return false;
      }
    }
    return false;
  }

  /** The top centre of the nearest solid block beside lava within {@code reach} blocks, or null. */
  private static @Nullable Vec3 edge(PlayerRef player, int reach) {
    BlockRef base = player.world().blockAt(player.location()).relative(BlockFace.DOWN);
    Vec3 best = null;
    double bestDistance = Double.MAX_VALUE;
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        for (int dy = -2; dy <= 1; dy++) {
          BlockRef block = base.relative(dx, dy, dz);
          if (!block.isSolid() || LAVA.equals(block.type()) || !block.relative(BlockFace.UP).isPassable()) {
            continue;
          }
          double distance = (dx * dx) + (dz * dz);
          if (distance < bestDistance) {
            bestDistance = distance;
            best = new Vec3(block.x() + 0.5D, block.y() + 1D, block.z() + 0.5D);
          }
        }
      }
    }
    return best;
  }

  /** Floats a sliding player over lava until the skim length is used up. */
  private final class Skim {
    private final PlayerRef player;
    private final double blocks;
    private double skimmed;
    private int ticks;

    private final Surface surface;

    private Skim(PlayerRef player, double blocks) {
      this.player = player;
      this.blocks = blocks;
      this.surface = SurfacePort.current().grant(player, new SurfaceSpec(getId(), SurfaceSpec.Medium.LAVA, 1.5D,
          getConfig().maxSkimTicks)).orElse(null);
    }

    private void step() {
      if (!player.isOnline() || player.isDead() || skimmed >= blocks || ticks++ > getConfig().maxSkimTicks) {
        if (surface != null) {
          surface.end();
        }
        return;
      }
      BlockRef feet = player.world().blockAt(player.location());
      boolean overLava = LAVA.equals(feet.type()) || LAVA.equals(feet.relative(BlockFace.DOWN).type());
      if (overLava) {
        Vec3 velocity = player.velocity();
        double horizontal = velocity.withY(0D).length();
        skimmed += Math.max(horizontal, 0.1D);
        if (surface == null) {
          MotionPush.velocity(player, velocity.withY(Math.max(velocity.y(), 0D) + getConfig().skimLift));
        }
        player.setFireTicks(0);
        skimmingUntil.put(player.uuid(), AgilityMoves.now() + 10L);
        if (ticks % 3 == 0) {
          cue(player.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId())
              .number("dx", -player.velocity().x()).number("dz", -player.velocity().z()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.LAVA, 2, 0.2D));
        }
      } else if (!AgilityMoves.sliding(player)) {
        return;
      }
      AdaptApi.scheduler().runEntity(player, this::step, 1L);
    }
  }

  @ConfigDescription("Slides skim across lava without burning, and dashes falling into lava carry on to an edge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks of lava one slide can skim at levels 1, 2 and 3.", impact = "Higher values cross wider lava.")
    double[] skimBlocksByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Farthest edge a dash looks for at levels 1, 2 and 3, in blocks.", impact = "Higher values rescue longer falls into lava.")
    int[] edgeBlocksByLevel = {3, 4, 5};
    @ConfigDoc(value = "Upward push each tick while skimming, in blocks per tick.", impact = "Higher values keep you higher over the lava.")
    double skimLift = 0.06D;
    @ConfigDoc(value = "Ticks a skim lasts at most.", impact = "Higher values allow slower skims.")
    int maxSkimTicks = 60;
    @ConfigDoc(value = "Ticks after a dash a fall into lava is watched for.", impact = "Higher values catch longer dashes.")
    int dashWatchTicks = 30;
    @ConfigDoc(value = "Blocks below you checked for lava.", impact = "Higher values react to lava further down.")
    int lavaDepth = 3;
    @ConfigDoc(value = "Fastest carry toward the edge, in blocks per tick.", impact = "Higher values carry you there quicker.")
    double maxCarrySpeed = 0.9D;
    @ConfigDoc(value = "Upward push of the carry, in blocks per tick.", impact = "Higher values lift you over the lip.")
    double carryLift = 0.35D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
