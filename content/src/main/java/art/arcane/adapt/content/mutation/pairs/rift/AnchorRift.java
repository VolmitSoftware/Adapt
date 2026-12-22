package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.chronos.KernelGrants;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.kinetics.KineticsDive;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMeteorCadence;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftDescent;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.RiftDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Kinetics, third ability: Rift Descent cancels a launch the way it cancels levitation. A descent press
 * with a mace in hand while levitating, or while a wind-charge or Kinetics launch carries you up, stops the climb and
 * starts a dive, and landing it smashes the ground around you with the height you fell.
 */
public final class AnchorRift extends PairAbility<AnchorRift.Config> {
  private static final Id CUE = Id.adapt("rift/anchor_rift");
  private static final Id DIVE = AnchorRiftKernel.CUE;

  private static final int AUTOMATIC_CHECK_TICKS = 2;
  private Subscription bound = Subscription.NONE;
  private static final long DIVE_TIMEOUT_MILLIS = 15_000L;
  private static final long LAUNCH_TICKS = 60L;
  private static final long PREDICTION_LATENCY_TICKS = 3L;
  private static final Id WATER = Id.minecraft("water");
  private static final Id BUBBLE_COLUMN = Id.minecraft("bubble_column");
  private static final Id SLIME_BLOCK = Id.minecraft("slime_block");
  private final Map<UUID, Boolean> levitating = playerState();
  private final Map<UUID, Dive> dives = playerState();
  private final KineticsDive dive = new KineticsDive(this, playerState(), playerState(), playerState());
  private final Map<UUID, Boolean> armed = playerState();
  private final Map<UUID, Launch> launches = playerState();
  private final Map<UUID, Long> acceptUntil = playerState();
  /** A fast rise that started on slime, in water or on a climb: the rest of it never opens a window. */
  private final Map<UUID, Boolean> refusedRises = playerState();
  private final KernelGrants kernel = new KernelGrants(AnchorRiftKernel.ID, this::dived);

  public AnchorRift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    needs(PlatformNeed.item("mace"), PlatformNeed.nativeAttribute(Attributes.GRAVITY));
    requires(RiftDescent.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().fallCapByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    bound = BindingRoute.on(this, RiftDeclarations.DESCENT, this::descended);
  }

  @Override
  public void unregister() {
    bound.cancel();
    dive.endMeteors();
    super.unregister();
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (e.isSneaking() && BindingRoute.vanilla(player, RiftDeclarations.DESCENT)
        && player.effect(RiftDescent.LEVITATION) != null && getActiveLevel(player) > 0) {
      levitating.put(player.uuid(), Boolean.TRUE);
    }
  }

  /**
   * The descent binding on its own key: the dive follows once Rift Descent has dropped the levitation, or at once
   * during a launch.
   */
  private void descended(PlayerRef player) {
    if (player.effect(RiftDescent.LEVITATION) != null && getActiveLevel(player) > 0) {
      AdaptApi.scheduler().runEntity(player, () -> released(player), 1L);
      return;
    }
    if (launchAccepts(player)) {
      anchored(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (levitating.remove(player.uuid()) != null) {
      released(player);
      return;
    }
    if (e.isSneaking() && BindingRoute.vanilla(player, RiftDeclarations.DESCENT) && launchAccepts(player)) {
      anchored(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.entity() instanceof PlayerRef player && e.newEffect() != null && e.action() == EntityPotionEffectEvent.Action.ADDED
        && RiftDescent.LEVITATION.equals(e.newEffect().type()) && getActiveLevel(player) > 0 && readyToFire(player)) {
      arm(player);
      AdaptApi.scheduler().runEntity(player, () -> released(player), AUTOMATIC_CHECK_TICKS);
    }
  }

  /** Rift Descent's release applied to a launch: the climb stops dead, then the dive starts from here. */
  private void anchored(PlayerRef player) {
    launches.remove(player.uuid());
    int level = getActiveLevel(player);
    if (!fire(player, null, player.location(), false)) {
      return;
    }
    Vec3 velocity = player.velocity();
    player.setVelocity(new Vec3(velocity.x(), Math.min(0D, velocity.y()), velocity.z()));
    RiftDescent.release(this, player, cooldownMillis(level) / 1000D);
  }

  /** Inside a launch window with room to dive, a mace in hand and the ability ready. */
  private boolean launchAccepts(PlayerRef player) {
    return launches.containsKey(player.uuid()) && clearance(player.location())
        && ItemKinds.isMace(player.inventory().mainHand()) && getActiveLevel(player) > 0 && readyToFire(player);
  }

  private boolean clearance(Loc feet) {
    WorldRef world = feet.world();
    for (int below = 1; below <= getConfig().anchorClearance; below++) {
      if (!world.blockAt(feet.blockX(), feet.blockY() - below, feet.blockZ()).isPassable()) {
        return false;
      }
    }
    return true;
  }

  /** Airborne under its own power: no ground, mount, ladder, elytra, flight, water, bubble column or slime under it. */
  private static boolean launchable(PlayerRef player, Loc from) {
    if (player.isOnGround() || player.vehicle() != null || player.isClimbing() || player.isGliding()
        || player.isFlying() || player.isInWater()) {
      return false;
    }
    WorldRef world = from.world();
    Id at = world.blockAt(from.blockX(), from.blockY(), from.blockZ()).type();
    Id under = world.blockAt(from.blockX(), from.blockY() - 1, from.blockZ()).type();
    return !WATER.equals(at) && !BUBBLE_COLUMN.equals(at) && !SLIME_BLOCK.equals(under);
  }

  /**
   * Opens a launch window on a lift faster than any jump or climb, follows it over the apex, and closes it on landing,
   * any excluded state, a world change, its time limit, or a drop of {@code launchFallGrace} below the peak. While it
   * is open the client's dive charge follows whether the server would accept the press.
   */
  private void track(PlayerRef player, Loc from, Loc to) {
    UUID id = player.uuid();
    long tick = AdaptApi.clock().tick();
    Launch launch = launches.get(id);
    if (launch == null) {
      if (to.y() <= from.y() || player.isOnGround()) {
        refusedRises.remove(id);
        return;
      }
      if (to.y() - from.y() <= getConfig().launchSpeed || refusedRises.containsKey(id) || !to.sameWorld(from)) {
        return;
      }
      if (!launchable(player, from)) {
        refusedRises.put(id, Boolean.TRUE);
        return;
      }
      launches.put(id, new Launch(to.y(), tick));
      predict(player, tick);
      return;
    }
    if (player.isOnGround() || !to.sameWorld(from) || !launchable(player, from) || tick - launch.startTick() > LAUNCH_TICKS
        || to.y() < launch.peakY() - getConfig().launchFallGrace) {
      launches.remove(id);
      disarm(player);
      return;
    }
    if (to.y() > launch.peakY()) {
      launches.put(id, new Launch(to.y(), launch.startTick()));
    }
    predict(player, tick);
  }

  private void predict(PlayerRef player, long tick) {
    if (launchAccepts(player)) {
      acceptUntil.put(player.uuid(), tick + PREDICTION_LATENCY_TICKS);
      arm(player);
    } else {
      disarm(player);
    }
  }

  /**
   * Where the client predicts motion, a levitating or launched player with a mace in hand gets one dive charge, so the
   * descent press starts the dive on their client the same tick.
   */
  private void arm(PlayerRef player) {
    if (!KernelGrants.available()) {
      return;
    }
    kernel.sync(player, new MotionTuning(getActiveLevel(player), Map.of(
        AnchorRiftKernel.ACCEL, getConfig().acceleration,
        AnchorRiftKernel.TERMINAL, getConfig().terminalFallSpeed,
        AnchorRiftKernel.GRAVITY, 1D + getConfig().gravityBoost)));
    boolean mace = ItemKinds.isMace(player.inventory().mainHand());
    MotionLedger.port().charge(player, AnchorRiftKernel.ID, mace ? 1 : 0, 0);
    if (mace) {
      armed.put(player.uuid(), Boolean.TRUE);
    }
  }

  private void disarm(PlayerRef player) {
    if (armed.remove(player.uuid()) != null) {
      MotionLedger.port().charge(player, AnchorRiftKernel.ID, 0, 0);
    }
  }

  /**
   * The client started the dive on the descent press: the server books it from the same height when it would have
   * accepted the press, keeps a dive the sneak packet for that press already booked, and otherwise ends the client's
   * dive so it falls normally.
   */
  private void dived(PlayerRef player, MotionResult result) {
    if (result.cue() == null || !AnchorRiftKernel.CUE.equals(result.cue().id())) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      disarm(player);
      boolean accepted = player.effect(RiftDescent.LEVITATION) != null
          || AdaptApi.clock().tick() <= acceptUntil.getOrDefault(player.uuid(), Long.MIN_VALUE);
      launches.remove(player.uuid());
      acceptUntil.remove(player.uuid());
      Dive booked = dives.get(player.uuid());
      if (booked != null && AdaptApi.clock().tick() - booked.bookedTick() <= PREDICTION_LATENCY_TICKS) {
        return;
      }
      if (accepted && player.isOnline() && booked == null && getActiveLevel(player) > 0
          && ItemKinds.isMace(player.inventory().mainHand()) && fire(player, null, player.location(), false)) {
        return;
      }
      MotionLedger.port().enter(player, AnchorRiftKernel.ID, 0, Vec3.ZERO);
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Dive current = dives.get(player.uuid());
    Loc to = e.to();
    if (to != null && current == null) {
      track(player, e.from(), to);
    }
    if (player.effect(RiftDescent.LEVITATION) != null && armed.containsKey(player.uuid())) {
      acceptUntil.put(player.uuid(), AdaptApi.clock().tick() + PREDICTION_LATENCY_TICKS);
    }
    if (current == null && to != null && player.isOnGround() && armed.containsKey(player.uuid())
        && player.effect(RiftDescent.LEVITATION) == null) {
      disarm(player);
    }
    if (current == null || to == null) {
      return;
    }
    if (System.currentTimeMillis() - current.startedAt() > DIVE_TIMEOUT_MILLIS || !to.sameWorld(e.from())) {
      end(player);
      return;
    }
    if (player.isOnGround()) {
      end(player);
      smash(player, current, to);
      return;
    }
    if (!current.predicted() && to.y() < e.from().y() && !cadenceHolds(player)) {
      dive.refresh(player, pull());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    end(e.player());
    armed.remove(e.player().uuid());
    launches.remove(e.player().uuid());
    acceptUntil.remove(e.player().uuid());
    refusedRises.remove(e.player().uuid());
    kernel.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (player.isOnGround()) {
      return Outcome.MISSED;
    }
    boolean predicted = kernel.granted(player);
    dives.put(player.uuid(), new Dive(player.location().y(), byLevel(getConfig().fallCapByLevel, use.level()),
        System.currentTimeMillis(), AdaptApi.clock().tick(), predicted));
    if (predicted) {
      MotionLedger.port().enter(player, AnchorRiftKernel.ID, AnchorRiftKernel.DIVING, Vec3.ZERO);
      RiftFidelity.tear(this, player.location().add(0D, player.height() + 1D, 0D), player);
    } else {
      if (!cadenceHolds(player)) {
        dive.refresh(player, pull());
      }
      if (MotionLedger.port().available()) {
        MotionLedger.port().impulse(player, new Vec3(0D, -getConfig().acceleration, 0D));
        RiftFidelity.tear(this, player.location().add(0D, player.height() + 1D, 0D), player);
      }
    }
    cue(player, FxCue.of(DIVE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 12, 0, 0.5D, 0, 0.3D, 0.05D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.5F, 0.6F));
    return Outcome.INSTANT;
  }

  /** Starts the dive once the levitation is gone, the player is in the air and a mace is in hand. */
  private void released(PlayerRef player) {
    if (player.isOnline() && player.effect(RiftDescent.LEVITATION) == null && !player.isOnGround()
        && ItemKinds.isMace(player.inventory().mainHand()) && !dives.containsKey(player.uuid())
        && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  /**
   * Meteor Cadence, or Comet in its place on a mutated Kinetics, already pulls this dive down; its gravity and Anchor
   * Rift's are never stacked.
   */
  private static boolean cadenceHolds(PlayerRef player) {
    return holds(PairAbility.owned(KineticsMeteorCadence.ID, KineticsMeteorCadence.class), player)
        || holds(PairAbility.owned(Comet.ID, Comet.class), player);
  }

  private static boolean holds(@Nullable SimpleAdaptation<?> dive, PlayerRef player) {
    return dive != null && dive.getActiveLevel(player) > 0 && (KineticsMeteorCadence.holdsDive(player)
        || dive.preference(player, KineticsMeteorCadence.CONTROL) == KineticsMeteorCadence.Control.AUTOMATIC);
  }

  private void smash(PlayerRef player, Dive landed, Loc at) {
    double fallen = Math.min(landed.cap(), landed.startY() - at.y());
    if (fallen < getConfig().minimumFall) {
      return;
    }
    double damage = fallen * getConfig().damagePerBlock;
    double radius = getConfig().radius;
    double share = fallen / Math.max(1D, landed.cap());
    if (ShockPort.current().available()) {
      ShockPort.current().shock(at, new ShockSpec(radius * (0.5D + (0.5D * share)), 0.4D + share, 6, player));
    }
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof LivingRef living && !living.uuid().equals(player.uuid()) && living.isValid()
          && !living.isDead() && living.location().distanceSquared(at) <= radius * radius
          && canDamageTarget(player, living)) {
        RiftFidelity.outline(player, "anchor_rift:" + living.uuid(), living, RiftFidelity.TEAR, 10, false);
        living.damage(damage, player);
      }
    }
    cue(at, new FxCue(CUE, RiftCues.radius(radius)), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> {
          cueFx.particle(Particles.EXPLOSION, 1, 0, 0.2D, 0, 0.4D, 0D).sound(Sounds.BLOCK_ANVIL_LAND, 0.7F, 0.6F);
          RiftCues.ringRig(this, at, player, radius * 0.4D, radius);
          RiftCues.crackRig(this, at, player, radius * 0.6D, 4, 20);
        });
  }

  private void end(PlayerRef player) {
    Dive ended = dives.remove(player.uuid());
    if (ended != null && !ended.predicted()) {
      dive.end(player);
    }
  }

  private KineticsDive.Pull pull() {
    return new KineticsDive.Pull(getConfig().gravityBoost, getConfig().dragCut, getConfig().acceleration,
        getConfig().terminalFallSpeed);
  }

  /** {@code bookedTick} lets the client's report of the same press, arriving after the sneak packet, leave it running. */
  private record Dive(double startY, double cap, long startedAt, long bookedTick, boolean predicted) {
  }

  private record Launch(double peakY, long startTick) {
  }

  @ConfigDescription("Rift Descent cancels levitation or a launch with a mace in hand into a dive that smashes the ground on landing.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks of fall the landing smash counts, at levels 1, 2 and 3.", impact = "Higher values let longer falls hit harder.")
    double[] fallCapByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Damage the landing smash deals for each block fallen.", impact = "Higher values make every counted block hit harder.")
    double damagePerBlock = 0.75D;
    @ConfigDoc(value = "Reach of the landing smash around you, in blocks.", impact = "Higher values hit more creatures around the landing.")
    double radius = 3D;
    @ConfigDoc(value = "Shortest fall that smashes on landing, in blocks.", impact = "Higher values ignore short drops.")
    double minimumFall = 2D;
    @ConfigDoc(value = "Gravity multiplier bonus while diving.", impact = "Higher values pull the dive down harder.")
    double gravityBoost = 0.6D;
    @ConfigDoc(value = "Air drag reduction while diving.", impact = "Higher values keep more fall speed.")
    double dragCut = 0.4D;
    @ConfigDoc(value = "Downward velocity added each tick while diving, in blocks per tick.", impact = "Higher values reach full fall speed sooner.")
    double acceleration = 0.35D;
    @ConfigDoc(value = "Fastest fall speed the dive itself produces, in blocks per tick.", impact = "Higher values let the dive fall faster.")
    double terminalFallSpeed = 3.5D;
    @ConfigDoc(value = "Upward speed in one move that counts as a launch, in blocks per tick; a jump is 0.42.", impact = "Lower values let weaker launches open the window; at or below 0.42 a jump opens it.")
    double launchSpeed = 0.5D;
    @ConfigDoc(value = "Blocks below a launch's peak you may fall and still anchor it.", impact = "Higher values keep the window open longer after the apex.")
    double launchFallGrace = 1.5D;
    @ConfigDoc(value = "Open blocks needed straight below your feet to anchor a launch.", impact = "Higher values need a taller launch before the press works.")
    int anchorClearance = 3;

    public Config() {
      cooldownMillisByLevel = new long[]{5000L, 4000L, 3000L};
    }
  }
}
