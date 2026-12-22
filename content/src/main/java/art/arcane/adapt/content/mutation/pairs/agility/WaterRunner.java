package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityMountEvent;
import art.arcane.adapt.platform.event.entity.EntityToggleGlideEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Seaborne, first ability: sprinting onto water at Slipstream speed keeps you running on its surface
 * for as long as the sprint holds. On servers without the movement kernel the water ahead of the runner is shown to
 * the runner alone as barrier blocks, sent ahead along the run and cleared behind; with it, the kernel holds the feet
 * on the surface. Either way the runner may ask to fly, so the floating check leaves the run alone.
 */
public final class WaterRunner extends PairAbility<WaterRunner.Config> {
  public static final Id CUE = Id.adapt("agility/water_runner");
  private static final Id KERNEL_OWNER = Id.adapt("agility/water_runner");
  private static final Id WATER = Id.minecraft("water");
  private static final Id BARRIER = Id.minecraft("barrier");
  private static final long TUNE_MILLIS = 1_000L;
  private static final long CHECK_TICKS = 10L;
  private static final double TICK_MILLIS = 50D;
  private static final double SAMPLE_STEP = 0.5D;
  private static final double BODY_HALF_WIDTH = 0.3D;
  private final Map<UUID, Run> runs = playerState();
  private final MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_WATER_RUN);

  public WaterRunner(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
    requires(Slipstream.ID);
    setInterval(TUNE_MILLIS);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0) {
      end(player);
    }
    kernel.sync(player, KERNEL_OWNER, new MotionTuning(Math.max(0, level), Map.of()));
  }

  @Override
  public void unregister() {
    for (UUID id : runs.keySet()) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      Run run = runs.remove(id);
      if (player != null && run != null) {
        release(player, run);
      }
    }
    kernel.clear(KERNEL_OWNER);
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().minProgress, 0), 1);
    statLore(v, Format.f(getConfig().leadBlocks), 2);
    statLore(v, Format.duration(byLevel(getConfig().wetMillisByLevel, level), 1), 3);
  }

  @Override
  public void onTick() {
    if (!MotionGrant.live()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> kernel.sync(player, KERNEL_OWNER,
            new MotionTuning(Math.max(0, getActiveLevel(player)), Map.of())));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Run run = runs.get(player.uuid());
    if (run != null) {
      follow(player, run, e.from(), e.to());
      return;
    }
    if (e.from().sameWorld(e.to()) && (e.from().x() != e.to().x() || e.from().z() != e.to().z()) && holds(player)
        && Slipstream.bonusShare(player) >= getConfig().minProgress - 1.0E-9D && getActiveLevel(player) > 0
        && surface(e.to()) != null) {
      fire(player, null, e.to(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSprintEvent e) {
    if (!e.isSprinting() && !AgilityMoves.sliding(e.player())) {
      end(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking() && !(getConfig().slideSkim && AgilityMoves.sliding(e.player()))) {
      end(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && e.damage() >= getConfig().breakDamage) {
      end(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityMountEvent e) {
    if (e.entity() instanceof PlayerRef player) {
      end(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityToggleGlideEvent e) {
    if (e.gliding() && e.entity() instanceof PlayerRef player) {
      end(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerQuitEvent e) {
    end(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (runs.containsKey(player.uuid()) || !holds(player)) {
      return Outcome.MISSED;
    }
    BlockStateRef barrier = MotionGrant.live() ? null : AdaptApi.platform().host().items().blockState(BARRIER);
    if (!MotionGrant.live() && barrier == null) {
      return Outcome.MISSED;
    }
    Run run = new Run(barrier, player.grantFlightRequests(), byLevel(getConfig().wetMillisByLevel, use.level()));
    runs.put(player.uuid(), run);
    kernel.arm(player, true);
    PlayerMoveEvent move = context(PlayerMoveEvent.class);
    Loc at = use.at() == null ? player.location() : use.at();
    if (!show(player, run, at, move == null ? player.velocity() : move.to().position().subtract(move.from().position()))
        || !watch(player, run)) {
      end(player);
      return Outcome.MISSED;
    }
    wet(player, run);
    footfall(player, at, true);
    return Outcome.QUIET;
  }

  /** Whether {@code player} is running as the surface needs: sprinting upright, or in a slide when slides skim. */
  private boolean holds(PlayerRef player) {
    boolean sliding = getConfig().slideSkim && AgilityMoves.sliding(player);
    return player.isOnline() && !player.isDead() && !player.isFlying() && !player.isGliding() && player.vehicle() == null
        && (sliding || (player.isSprinting() && !player.isSneaking()));
  }

  private boolean active(PlayerRef player) {
    return holds(player) && getActiveLevel(player) > 0 && requirementsMet(player);
  }

  /** A stationary runner may lose the mutation without sending another movement packet. */
  private boolean watch(PlayerRef player, Run run) {
    return AdaptApi.scheduler().runEntity(player, () -> {
      if (runs.get(player.uuid()) != run) {
        return;
      }
      if (!active(player) || AgilityMoves.now() - run.lastStep >= CHECK_TICKS
          || surface(player.location()) == null || !watch(player, run)) {
        end(player);
      }
    }, CHECK_TICKS);
  }

  private void follow(PlayerRef player, Run run, Loc from, Loc to) {
    if (!from.sameWorld(to) || !active(player) || surface(to) == null) {
      end(player);
      return;
    }
    Vec3 step = to.position().subtract(from.position()).withY(0D);
    if (!show(player, run, to, step)) {
      end(player);
      return;
    }
    player.setFallDistance(0F);
    wet(player, run);
    if (step.lengthSquared() > 1.0E-6D) {
      run.lastStep = AgilityMoves.now();
    }
    run.travelled += step.length();
    if (run.travelled >= getConfig().footfallBlocks) {
      run.travelled = 0D;
      footfall(player, to, false);
    }
  }

  /** The water block whose top the feet at {@code at} rest on, or null when the feet are not over open water. */
  private static @Nullable BlockRef surface(Loc at) {
    WorldRef world = at.world();
    if (world == null) {
      return null;
    }
    BlockRef below = world.blockAt(at.blockX(), (int) Math.floor(at.y() - SAMPLE_STEP), at.blockZ());
    return WATER.equals(below.type()) && !WATER.equals(world.blockAt(at.blockX(), (int) Math.floor(at.y() + 0.1D),
        at.blockZ()).type()) ? below : null;
  }

  /** Sends barriers over the water under and ahead of the runner and puts back what fell behind. */
  private boolean show(PlayerRef player, Run run, Loc at, Vec3 motion) {
    if (run.barrier == null) {
      return true;
    }
    Vec3 heading = motion.withY(0D);
    double speed = heading.length();
    Vec3 unit = speed > 1.0E-4D ? heading.multiply(1D / speed) : Vec3.ZERO;
    double lead = Math.min(Math.min(16D, getConfig().leadBlocks), Math.max(getConfig().minLeadBlocks,
        Math.ceil(speed * (player.pingMillis() + TICK_MILLIS) / TICK_MILLIS)));
    Vec3 side = new Vec3(-unit.z(), 0D, unit.x()).multiply(BODY_HALF_WIDTH);
    Map<Long, BlockRef> wanted = new HashMap<>();
    int y = (int) Math.floor(at.y() - SAMPLE_STEP);
    for (double reach = 0D; reach <= lead + 1.0E-6D; reach += SAMPLE_STEP) {
      Vec3 point = at.position().add(unit.multiply(reach));
      for (Vec3 offset : new Vec3[]{Vec3.ZERO, side, side.multiply(-1D)}) {
        Vec3 sample = point.add(offset);
        BlockRef cell = at.world().blockAt((int) Math.floor(sample.x()), y, (int) Math.floor(sample.z()));
        if (WATER.equals(cell.type()) && !WATER.equals(cell.relative(BlockFace.UP).type())) {
          wanted.put(key(cell), cell);
        }
      }
    }
    for (Map.Entry<Long, BlockRef> shown : Map.copyOf(run.shown).entrySet()) {
      if (!wanted.containsKey(shown.getKey())) {
        run.shown.remove(shown.getKey());
        restore(player, shown.getValue());
      }
    }
    for (Map.Entry<Long, BlockRef> cell : wanted.entrySet()) {
      if (!run.shown.containsKey(cell.getKey())) {
        if (!AdaptApi.platform().viewers().sendBlockState(player, cell.getValue().location(), run.barrier)) {
          return false;
        }
        run.shown.put(cell.getKey(), cell.getValue());
      }
    }
    return !run.shown.isEmpty();
  }

  private void wet(PlayerRef player, Run run) {
    long now = System.currentTimeMillis();
    if (now >= run.nextWetMillis) {
      run.nextWetMillis = now + TUNE_MILLIS;
      SeaborneWet.stayWet(player.uuid(), now + run.wetMillis);
    }
  }

  private void footfall(PlayerRef player, Loc at, boolean start) {
    Vec3 heading = player.velocity().withY(0D);
    Vec3 unit = heading.lengthSquared() > 1.0E-6D ? heading.normalize() : player.location().direction().withY(0D);
    FxCue cue = new FxCue(CUE, AgilityMoves.args(this).flag("start", start).number("dx", unit.x())
        .number("dz", unit.z()).build());
    cue(at, cue, FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      fx.burst(Particles.SPLASH, start ? 10 : 4, 0.3D);
      if (start) {
        fx.sound(Sounds.ENTITY_PLAYER_SPLASH, 0.6F, 1.3F);
      } else {
        fx.sound(Sounds.ENTITY_PLAYER_SPLASH, 0.2F, 1.8F);
      }
    });
  }

  private void end(PlayerRef player) {
    Run run = runs.remove(player.uuid());
    if (run != null) {
      release(player, run);
    }
  }

  private void release(PlayerRef player, Run run) {
    if (run.flight) {
      player.revokeFlightRequests();
    }
    kernel.arm(player, false);
    if (player.isOnline()) {
      for (BlockRef cell : run.shown.values()) {
        if (player.location().sameWorld(cell.location())) {
          restore(player, cell);
        }
      }
    }
    run.shown.clear();
  }

  private static void restore(PlayerRef player, BlockRef cell) {
    BlockRef real = cell.location().world().blockAt(cell.location().blockX(), cell.location().blockY(),
        cell.location().blockZ());
    AdaptApi.platform().viewers().sendBlockState(player, real.location(), real.state());
  }

  private static long key(BlockRef cell) {
    Loc at = cell.location();
    return ((long) at.blockX() & 0x3FFFFFFL) << 38 | ((long) at.blockZ() & 0x3FFFFFFL) << 12 | ((long) at.blockY() & 0xFFFL);
  }

  /** One run across water: the barriers the runner's client is shown and whether this run holds a flight grant. */
  private static final class Run {
    private final @Nullable BlockStateRef barrier;
    private final boolean flight;
    private final long wetMillis;
    private final Map<Long, BlockRef> shown = new HashMap<>();
    private double travelled;
    private long nextWetMillis;
    private long lastStep = AgilityMoves.now();

    private Run(@Nullable BlockStateRef barrier, boolean flight, long wetMillis) {
      this.barrier = barrier;
      this.flight = flight;
      this.wetMillis = wetMillis;
    }
  }

  @ConfigDescription("Sprinting onto water fast enough keeps you running on its surface until you stop.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Slipstream's top run speed needed to step onto the water.", impact = "Lower values let slower runs reach the water.")
    double minProgress = 0.4D;
    @ConfigDoc(value = "Most blocks ahead of the runner the surface is held, for fast runs and high ping.", impact = "Higher values hide more lag but show more of the path.")
    double leadBlocks = 3D;
    @ConfigDoc(value = "Fewest blocks ahead of the runner the surface is held.", impact = "Higher values keep slow runs safer.")
    double minLeadBlocks = 2D;
    @ConfigDoc(value = "Whether a Slipstream slide skims across the water as well.", impact = "Off makes a slide drop you in.")
    boolean slideSkim = true;
    @ConfigDoc(value = "Milliseconds each second of running keeps you wet at levels 1, 2 and 3.", impact = "Higher values keep Leviathan's wet bonuses longer after the run.")
    long[] wetMillisByLevel = {1_500L, 2_500L, 3_500L};
    @ConfigDoc(value = "Damage from one hit that breaks the run and drops you in.", impact = "Lower values make the run easier to break.")
    double breakDamage = 4D;
    @ConfigDoc(value = "Blocks run between two splash footfalls.", impact = "Lower values splash more often.")
    double footfallBlocks = 1.2D;
  }
}
