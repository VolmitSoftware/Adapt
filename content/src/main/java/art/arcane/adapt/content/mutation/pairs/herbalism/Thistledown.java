package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.blocks.HerbalismFuel;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Herbalism leading Agility, second ability: hold jump while falling after an Air Dash, a Super Jump or a wall kick and
 * drift like a seed on the wind, falling slowly and keeping your run speed. Each drift costs a seed or crop. The Adapt
 * client drifts on the predicted drift kernel; vanilla clients on a GRAVITY modifier (Slow Falling before 1.20.5) with
 * server speed top-ups.
 */
public final class Thistledown extends PairAbility<Thistledown.Config> {
  public static final Id KERNEL = Id.adapt("herbalism/thistledown");
  public static final Id BINDING = Id.adapt("herbalism/thistledown");
  static final String CUE = "thistledown";
  static final String GRAVITY_SLOT = "thistledown";
  static final String STAT_DRIFTS = "herbalism.thistledown.drifts";
  private static final Id AIRTIME = Id.adapt("herbalism/thistledown");
  private static final Id SLOW_FALLING = Id.minecraft("slow_falling");
  private static final Id DRIFT_SOUND = Id.minecraft("block.cherry_leaves.step");
  private final MotionGrant kernel = MotionGrant.of(KERNEL);
  private final boolean nativeGravity = PlatformNeed.usable(List.of(PlatformNeed.nativeAttribute(Attributes.GRAVITY)));
  private final Map<UUID, Long> eligible = playerState();
  private final Map<UUID, Boolean> jumpKeys = playerState();
  private final Map<UUID, Boolean> armed = playerState();
  private final Map<UUID, Drift> drifts = playerState();
  private final List<Subscription> launches = new ArrayList<>();

  public Thistledown(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dandelion"));
    requires(Skyrunner.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().driftTicksByLevel, level) * 50L, 1), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    launches.add(AgilityAirDash.onDash((PlayerRef player, Vec3 direction) -> launched(player)));
    launches.add(Skyrunner.onDash(this::launched));
    launches.add(AgilitySuperJump.onJump(this::launched));
    launches.add(AgilityWallJump.onKick(this::launched));
    kernel.onAct(KERNEL, (PlayerRef player, MotionResult result) -> acted(player));
  }

  @Override
  public void unregister() {
    for (Subscription launch : launches) {
      launch.cancel();
    }
    launches.clear();
    kernel.clear(KERNEL);
    for (Drift drift : List.copyOf(drifts.values())) {
      end(drift.player(), false);
    }
    super.unregister();
  }

  /** An Air Dash, Super Jump or wall kick opens the drift for this airtime. */
  void launched(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    eligible.put(player.uuid(), AdaptApi.clock().millis() + getConfig().eligibleMillis);
    tryStart(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInputEvent e) {
    PlayerRef player = e.player();
    jumpKeys.put(player.uuid(), e.input().jump());
    if (!e.input().jump()) {
      end(player, false);
    } else {
      tryStart(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Drift drift = drifts.get(player.uuid());
    if (drift == null) {
      if (player.isOnGround()) {
        eligible.remove(player.uuid());
        disarm(player);
      } else {
        tryStart(player);
      }
      return;
    }
    if (player.isOnGround() || player.isInWater()) {
      end(player, true);
      return;
    }
    if (!drift.kernel() && !jumping(player)) {
      end(player, false);
      return;
    }
    player.setFallDistance(0F);
    if (!drift.kernel()) {
      carry(player, drift);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player) {
      end(player, false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    forget(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    forget(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    forget(e.player());
    jumpKeys.remove(e.player().uuid());
  }

  private void tryStart(PlayerRef player) {
    Long until = eligible.get(player.uuid());
    int level = getActiveLevel(player);
    if (until == null || AdaptApi.clock().millis() > until || level <= 0 || drifts.containsKey(player.uuid())
        || !airborne(player) || player.velocity().y() >= 0D) {
      return;
    }
    if (MotionGrant.live()) {
      arm(player, level);
      return;
    }
    if (jumping(player)) {
      fire(player, null, player.location(), false, Start.SERVER);
    }
  }

  /** Falling, off the ground, out of water, not gliding, flying or riding, and no drift yet this airtime. */
  boolean airborne(PlayerRef player) {
    return !player.isOnGround() && !player.isInWater() && !player.isGliding() && !player.isFlying()
        && player.vehicle() == null && AgilityMoves.Airtime.count(player, AIRTIME) == 0;
  }

  /** Arms the kernel once per airtime: the Adapt client drifts as soon as jump is held while falling. */
  private void arm(PlayerRef player, int level) {
    if (armed.putIfAbsent(player.uuid(), true) != null) {
      return;
    }
    kernel.sync(player, KERNEL, tuning(level, driftTicks(player, level)));
    kernel.charge(player, 1, 0);
  }

  private void disarm(PlayerRef player) {
    if (armed.remove(player.uuid()) != null) {
      kernel.charge(player, 0, 0);
    }
  }

  /** The client started or continued a drift: the first act pays for it, every act keeps the fall harmless. */
  private void acted(PlayerRef player) {
    if (drifts.containsKey(player.uuid())) {
      player.setFallDistance(0F);
      return;
    }
    if (!fire(player, null, player.location(), false, Start.KERNEL)) {
      stopKernel(player);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Start start = context(Start.class);
    PlayerRef player = use.player();
    if (start == null || AgilityMoves.Airtime.count(player, AIRTIME) > 0
        || !HerbalismFuel.take(player, this, getConfig().seedCost)) {
      return Outcome.MISSED;
    }
    AgilityMoves.Airtime.take(player, AIRTIME, 1);
    eligible.remove(player.uuid());
    int ticks = driftTicks(player, use.level());
    boolean predicted = start == Start.KERNEL;
    if (!predicted) {
      hold(player, ticks);
    }
    FxAttach trail = Fx.attach(this, player, new FxCue(HerbalismFidelity.cueId(CUE), FxArgs.builder()
        .integer("ticks", ticks).build()), FxKind.AESTHETIC, player);
    Vec3 velocity = player.velocity();
    Drift drift = new Drift(player, predicted, Math.hypot(velocity.x(), velocity.z()), AdaptApi.clock().tick(), trail);
    drifts.put(player.uuid(), drift);
    player.setFallDistance(0F);
    if (!trail.active()) {
      Fx.now(this, player, FxPriority.TRAIL, FxKind.AESTHETIC, player)
          .particle(Particles.WHITE_ASH, 6, 0D, 0.8D, 0D, 0.3D, 0.01D)
          .sound(DRIFT_SOUND, 0.6F, 1.2F);
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (drifts.get(player.uuid()) == drift) {
        end(player, false);
      }
    }, ticks);
    addStat(player, STAT_DRIFTS, 1);
    return Outcome.QUIET;
  }

  /** Vanilla clients: the fall is held by gravity, and every few ticks the server tops up the kept speed. */
  private void hold(PlayerRef player, int ticks) {
    if (nativeGravity) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), GRAVITY_SLOT, Attributes.GRAVITY,
          getConfig().gravityScale - 1D, AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    } else {
      player.addEffect(EffectInstance.of(SLOW_FALLING, ticks, 0).withParticles(false).withIcon(false));
    }
  }

  private void carry(PlayerRef player, Drift drift) {
    long age = AdaptApi.clock().tick() - drift.startTick();
    if (age % Math.max(1, getConfig().topUpTicks) != 0L) {
      return;
    }
    Vec3 velocity = player.velocity();
    double fall = Math.max(-getConfig().fallPerTick, Math.min(0D, velocity.y()));
    double speed = Math.hypot(velocity.x(), velocity.z());
    double kept = Math.max(speed, drift.speed());
    Vec3 look = player.location().direction().withY(0D);
    Vec3 heading = speed > 1.0E-4D ? new Vec3(velocity.x() / speed, 0D, velocity.z() / speed)
        : look.lengthSquared() > 1.0E-6D ? look.normalize() : Vec3.ZERO;
    player.setVelocity(new Vec3(heading.x() * kept, fall, heading.z() * kept));
    if (!drift.trail().active()) {
      Fx.now(this, player, FxPriority.TRAIL, FxKind.AESTHETIC, player)
          .particle(Particles.WHITE_ASH, 2, 0D, 0.9D, 0D, 0.2D, 0.01D);
    }
  }

  /** Ends the player's drift; a landing plays the soft step. */
  void end(PlayerRef player, boolean landed) {
    Drift drift = drifts.remove(player.uuid());
    if (drift == null) {
      return;
    }
    if (drift.kernel()) {
      stopKernel(player);
    } else if (nativeGravity) {
      AdaptAttributeService.get().remove(player, getId().toString(), GRAVITY_SLOT, Attributes.GRAVITY);
    } else {
      player.removeEffect(SLOW_FALLING);
    }
    drift.trail().end();
    if (landed) {
      Fx.now(this, player, FxPriority.TRAIL, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_WOOL_STEP, 0.5F, 1.0F);
    }
  }

  /** Ends a predicted drift on the next client step and takes the charge back. */
  private void stopKernel(PlayerRef player) {
    armed.remove(player.uuid());
    kernel.charge(player, 0, 0);
    kernel.sync(player, KERNEL, tuning(getActiveLevel(player), 0));
  }

  private void forget(PlayerRef player) {
    end(player, false);
    disarm(player);
    eligible.remove(player.uuid());
  }

  /** The level's drift, or the short one while a player hit is recent. */
  int driftTicks(PlayerRef player, int level) {
    int ticks = byLevel(getConfig().driftTicksByLevel, level);
    return CombatTag.since(player, CombatTag.Side.TAKEN, true) < getConfig().pvpWindowMillis
        ? Math.min(ticks, getConfig().pvpDriftTicks) : ticks;
  }

  private MotionTuning tuning(int level, int ticks) {
    return new MotionTuning(level, Map.of("fall", getConfig().fallPerTick, "maxTicks", (double) ticks));
  }

  /** Held jump; before 1.21.2 the server never sees the jump key, so a held sneak stands in for it. */
  private boolean jumping(PlayerRef player) {
    Optional<PlayerInput> input = Integrations.input(player);
    if (input.isPresent()) {
      return input.get().jump();
    }
    Boolean key = jumpKeys.get(player.uuid());
    return key != null ? key : player.isSneaking();
  }

  /** Where the drift runs: the server's gravity hold or the client's predicted kernel. */
  private enum Start { SERVER, KERNEL }

  private record Drift(PlayerRef player, boolean kernel, double speed, long startTick, FxAttach trail) {
  }

  @ConfigDescription("Hold jump while falling after an Air Dash, Super Jump or wall kick to drift on the wind for a seed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest drift at levels 1, 2 and 3, in ticks.", impact = "Higher values carry you across wider gaps.")
    int[] driftTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Longest drift while a player hit is recent, in ticks.", impact = "Higher values let you drift away from a fight for longer.")
    int pvpDriftTicks = 30;
    @ConfigDoc(value = "How long after a player hits you the short drift applies, in milliseconds.", impact = "Higher values keep drifts short longer after a fight.")
    long pvpWindowMillis = 5_000L;
    @ConfigDoc(value = "Fastest fall while drifting, in blocks per tick.", impact = "Lower values drift down more slowly.")
    double fallPerTick = 0.08D;
    @ConfigDoc(value = "Share of normal gravity while drifting on a vanilla client.", impact = "Lower values hang longer between speed top-ups.")
    double gravityScale = 0.1D;
    @ConfigDoc(value = "Ticks between server speed top-ups on a vanilla client.", impact = "Lower values hold the speed more evenly.")
    int topUpTicks = 2;
    @ConfigDoc(value = "How long after an Air Dash, Super Jump or wall kick a drift can still start, in milliseconds.", impact = "Higher values give you longer to hold jump.")
    long eligibleMillis = 3_000L;
    @ConfigDoc(value = "Seeds or crops each drift costs.", impact = "Higher values make drifting dearer.")
    int seedCost = 1;
  }
}
