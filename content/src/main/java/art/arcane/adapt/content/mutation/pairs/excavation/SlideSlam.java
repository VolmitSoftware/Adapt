package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.adaptation.excavation.Slams;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Excavation leading Agility, third ability: a shovel right-click on the ground during a Slipstream slide fires
 * Landshaper's slam along the slide and carries the player down its whole line. Each target takes the slam plus a
 * bonus for the speed above walking and is thrown sideways off the path; each creature hit takes time off the slam
 * cooldown. From level 2 the slider takes no knockback; at level 3 the ride ends with Skyrunner's air charges full.
 */
public final class SlideSlam extends PairAbility<SlideSlam.Config> {
  public static final Id KERNEL = Id.adapt("excavation/slide_slam");
  private static final Id OWNER = Id.adapt("excavation/slide_slam");
  private static final String ROUTE = "excavation/slide_slam";
  private static final Id GROUND = Id.minecraft("dirt");
  private static final Id THUD = Id.minecraft("entity.player.big_fall");
  private static final int RIDGE_SETTLE = 6;
  private static final int DROP_LIMIT = 3;
  private final MotionGrant carry = MotionGrant.of(KERNEL);
  private final Map<UUID, Ride> rides = playerState();
  private Subscription pushes;

  /**
   * One ride down a slam line: its heading, its speed in blocks per tick, the ticks it has left and how much of the
   * slam cooldown its hits may still take off before the floor.
   */
  private static final class Ride {
    private final Vec3 heading;
    private final double speed;
    private final int level;
    private int left;
    private int accents;
    private long cuttable = -1L;
    private TaskHandle task;

    private Ride(Vec3 heading, double speed, int level, int ticks) {
      this.heading = heading;
      this.speed = speed;
      this.level = level;
      this.left = ticks;
    }
  }

  public SlideSlam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rooted_dirt"));
    requires(Landshaper.ID, Slipstream.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    Slams.route(ROUTE, this::slammed);
    pushes = Slams.modifier(ROUTE, (Slams.Pending pending, LivingRef target) -> {
      if (rides.containsKey(pending.owner().uuid())) {
        pending.cancelPush();
      }
    });
  }

  @Override
  public void unregister() {
    if (pushes != null) {
      pushes.cancel();
    }
    carry.clear(OWNER);
    for (Ride ride : rides.values()) {
      if (ride.task != null) {
        ride.task.cancel();
      }
    }
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().lengthByLevel, level), 1);
    statLore(v, onOff(level >= getConfig().noKnockbackFromLevel), 2);
    statLore(v, onOff(level >= getConfig().chargeRefillFromLevel), 3);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    boolean ground = e.action() == InteractAction.RIGHT_CLICK_BLOCK && e.clickedFace() == BlockFace.UP;
    boolean air = e.action() == InteractAction.RIGHT_CLICK_AIR && p.location().pitch() >= getConfig().airClickPitch;
    if ((!ground && !air) || (e.hand() != null && e.hand() != Hand.MAIN_HAND) || getActiveLevel(p) <= 0
        || ShovelInHand.resolve(p) == null || !sliding(p)) {
      return;
    }
    if (fire(p, null, p.location(), false)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    if (e.entity() instanceof PlayerRef p && (rides.containsKey(p.uuid()) || sliding(p))
        && getActiveLevel(p) >= getConfig().noKnockbackFromLevel) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Ride ride = rides.remove(e.player().uuid());
    if (ride != null && ride.task != null) {
      ride.task.cancel();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Landshaper landshaper = owned(Landshaper.ID, Landshaper.class);
    if (landshaper == null || rides.containsKey(p.uuid())) {
      return Outcome.MISSED;
    }
    Vec3 velocity = p.velocity();
    double own = Math.hypot(velocity.x(), velocity.z());
    Vec3 heading = own > 1.0E-3D ? new Vec3(velocity.x() / own, 0D, velocity.z() / own) : facing(p.location());
    double speed = Math.max(own, getConfig().sprintSpeed * (1D + runShare(p)));
    double bonus = speedBonus(speed * 20D, getConfig().walkSpeed, getConfig().damagePerSpeed, getConfig().maxSpeedBonus);
    int length = byLevel(getConfig().lengthByLevel, use.level());
    int ticks = (int) Math.ceil(length / speed);
    Ride ride = new Ride(heading, speed, use.level(), ticks);
    rides.put(p.uuid(), ride);
    if (!landshaper.rollingSlam(p, p::location, heading, ticks, getConfig().maxTargets, (LivingRef target) -> bonus)) {
      rides.remove(p.uuid());
      return Outcome.MISSED;
    }
    HudStatus.cooldown(p, this, landshaper.slamRemaining(p.uuid()));
    if (MotionGrant.live()) {
      carry.sync(p, OWNER, new MotionTuning(use.level(), Map.of("speed", speed, "length", (double) length)));
      carry.charge(p, 1, 0);
    }
    ride.task = AdaptApi.scheduler().repeatEntity(p, () -> step(p, ride), 0L, 1L, () -> end(p, ride));
    p.setFallDistance(0F);
    ridge(p, heading, length, ticks);
    return Outcome.QUIET;
  }

  /** One tick of the ride: the vanilla-client carry tops up the speed every few ticks; a wall or claim ends it. */
  private void step(PlayerRef p, Ride ride) {
    Loc at = p.location();
    if (ride.left-- <= 0 || !p.isOnline() || blocked(p, at, ride.heading)) {
      if (ride.task != null) {
        ride.task.cancel();
      }
      end(p, ride);
      return;
    }
    if (!MotionGrant.live() && ride.left % Math.max(1, getConfig().carryEveryTicks) == 0) {
      p.setVelocity(new Vec3(ride.heading.x() * ride.speed, p.velocity().y(), ride.heading.z() * ride.speed));
    }
  }

  private void end(PlayerRef p, Ride ride) {
    if (!rides.remove(p.uuid(), ride)) {
      return;
    }
    if (ride.level >= getConfig().chargeRefillFromLevel) {
      Skyrunner skyrunner = owned(Skyrunner.ID, Skyrunner.class);
      int level = skyrunner == null ? 0 : skyrunner.getActiveLevel(p);
      if (level > 0) {
        int full = skyrunner.getMidAirCharges(level);
        skyrunner.setCharges(p, full, full);
      }
    }
  }

  /** A wall or liquid one step ahead, a drop of more than three under it, or a step the claims refuse. */
  private boolean blocked(PlayerRef p, Loc at, Vec3 heading) {
    Loc next = at.add(heading.x(), 0D, heading.z());
    BlockRef feet = at.world().blockAt(next.blockX(), next.blockY(), next.blockZ());
    if (feet.isSolid() || feet.isLiquid()) {
      return true;
    }
    boolean floor = false;
    for (int down = 1; down <= DROP_LIMIT + 1 && !floor; down++) {
      floor = !feet.relative(0, -down, 0).isPassable();
    }
    return !floor || RiftBlink.admitPredicted(this, p, at, next) == null;
  }

  /** Each target the ride's slam hit is thrown off the path to its own side and shortens the slam cooldown. */
  private void slammed(Slams.Slam slam) {
    PlayerRef p = slam.owner();
    Ride ride = rides.get(p.uuid());
    Landshaper landshaper = owned(Landshaper.ID, Landshaper.class);
    if (ride == null || landshaper == null || slam.hit().isEmpty()) {
      return;
    }
    if (ride.cuttable < 0L) {
      ride.cuttable = Math.max(0L, landshaper.slamRemaining(p.uuid()) - getConfig().floorMillis);
    }
    Vec3 side = new Vec3(-ride.heading.z(), 0D, ride.heading.x());
    for (LivingRef target : slam.hit()) {
      Vec3 to = target.location().position().subtract(slam.origin().position());
      Vec3 away = (to.x() * side.x()) + (to.z() * side.z()) >= 0D ? side : side.multiply(-1D);
      target.setVelocity(away.multiply(getConfig().shoveSpeed).withY(getConfig().shoveLift));
      long cut = Math.min(getConfig().cutPerHitMillis, ride.cuttable);
      if (cut > 0L && !target.isDead() && !Mutations.farmed(p, target)) {
        ride.cuttable -= cut;
        landshaper.shortenSlam(p.uuid(), cut, getConfig().floorMillis);
      }
      if (ride.accents++ < Signature.ACCENT_CAP) {
        BlockRef under = groundUnder(target.location());
        ExcavationFidelity.cue(this, target, "slide_slam", FxArgs.builder().flag("hit", true)
                .id("block", under == null ? GROUND : under.type()).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
            (FxEmitter fx) -> fx.sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.9F, 0.6F)
                .sound(THUD, 0.8F, 0.7F));
      }
    }
    HudStatus.cooldown(p, this, landshaper.slamRemaining(p.uuid()));
  }

  /** The ridge of the ground's own block that runs ahead of the slider down the whole line. */
  private void ridge(PlayerRef p, Vec3 heading, int length, int ticks) {
    Loc at = p.location();
    BlockRef under = groundUnder(at);
    Id block = under == null ? GROUND : under.type();
    ExcavationFidelity.cue(this, at, "slide_slam", FxArgs.builder().id("block", block).vector("direction", heading)
            .integer("length", length).integer("ride", ticks).integer("ticks", ticks + RIDGE_SETTLE).build(), FxPriority.COMBAT,
        FxKind.FUNCTIONAL, p, (FxEmitter fx) -> {
          ridgeRig(p, at, block, heading, length, ticks);
          if (under != null) {
            fx.particle(Particles.blockCrack(under.state()), 8, heading.x(), 0.1D, heading.z(), 0.3D, 0.05D);
          }
          fx.sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1.0F, 0.6F);
        });
  }

  /** Plain viewers: a block display of the ground rides from the slider's feet to the line's end, then sinks. */
  private void ridgeRig(PlayerRef p, Loc at, Id block, Vec3 heading, int length, int ticks) {
    DisplayRig rig = DisplayRig.open(this, at, 32D + length, ticks + RIDGE_SETTLE + 2, FxKind.AESTHETIC, p,
        DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    BlockDisplayRef part = rig.block(block, ridgePose(heading, 1D, 0.5D), null);
    if (part == null) {
      rig.close();
      return;
    }
    rig.reveal();
    rig.pose(part, ridgePose(heading, length, 0.5D), Math.max(1, ticks));
    rig.later(Math.max(1, ticks), () -> rig.pose(part, ridgePose(heading, length, 0D), RIDGE_SETTLE));
    rig.later(ticks + RIDGE_SETTLE + 1, rig::close);
  }

  static Transform ridgePose(Vec3 heading, double along, double height) {
    return new Transform(new Vec3((heading.x() * along) - 0.4D, -0.1D, (heading.z() * along) - 0.4D), Quat.IDENTITY,
        new Vec3(0.8D, Math.max(0.001D, height), 0.8D), Quat.IDENTITY);
  }

  private static @Nullable BlockRef groundUnder(Loc at) {
    BlockRef below = at.world().blockAt(at.blockX(), at.blockY() - 1, at.blockZ());
    return below.isSolid() ? below : null;
  }

  private boolean sliding(PlayerRef p) {
    Slipstream slipstream = owned(Slipstream.ID, Slipstream.class);
    return slipstream != null && slipstream.sliding(p);
  }

  /** Slipstream's run bonus as a share of walking speed; the server cannot read a client's own run speed. */
  private double runShare(PlayerRef p) {
    Slipstream slipstream = owned(Slipstream.ID, Slipstream.class);
    return slipstream == null ? 0D : Math.max(0D, slipstream.bonus(p));
  }

  /** Extra damage for moving at {@code blocksPerSecond}: {@code perSpeed} for each block per second above walking. */
  static double speedBonus(double blocksPerSecond, double walkSpeed, double perSpeed, double cap) {
    return Math.min(cap, Math.max(0D, blocksPerSecond - walkSpeed) * perSpeed);
  }

  private static Vec3 facing(Loc at) {
    double yaw = Math.toRadians(at.yaw());
    return new Vec3(-Math.sin(yaw), 0D, Math.cos(yaw));
  }

  @ConfigDescription("Right-click the ground with a shovel while sliding to slam along the slide and ride the wave through.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Length of the slam line and the ride at levels 1, 2 and 3, in blocks.", impact = "Higher values carry you farther through the pack.")
    int[] lengthByLevel = {8, 10, 12};
    @ConfigDoc(value = "Damage added per block per second you were moving above walking speed.", impact = "Higher values reward faster slides more.")
    double damagePerSpeed = 1.5D;
    @ConfigDoc(value = "Most damage the speed adds to each target.", impact = "Higher values let fast slides hit harder.")
    double maxSpeedBonus = 9D;
    @ConfigDoc(value = "Walking speed, in blocks per second, above which the speed bonus counts.", impact = "Lower values give a bonus to slower slides.")
    double walkSpeed = 4.317D;
    @ConfigDoc(value = "Least ride speed, in blocks per tick; sprint speed.", impact = "Higher values carry you down the line faster.")
    double sprintSpeed = 0.28D;
    @ConfigDoc(value = "Milliseconds each creature hit takes off the slam cooldown.", impact = "Higher values let crowds reset the slam sooner.")
    long cutPerHitMillis = 1500L;
    @ConfigDoc(value = "Shortest slam cooldown the cuts can leave, in milliseconds.", impact = "Lower values allow slams closer together.")
    long floorMillis = 3000L;
    @ConfigDoc(value = "Level from which you take no knockback while sliding.", impact = "Lower values unlock it sooner.")
    int noKnockbackFromLevel = 2;
    @ConfigDoc(value = "Level from which the ride ends with Skyrunner's air charges full.", impact = "Lower values unlock it sooner.")
    int chargeRefillFromLevel = 3;
    @ConfigDoc(value = "Most creatures one ride hits.", impact = "Higher values hit more of a crowd.")
    int maxTargets = 12;
    @ConfigDoc(value = "Sideways speed a hit creature is thrown off the path, in blocks per tick.", impact = "Higher values clear the path wider.")
    double shoveSpeed = 0.7D;
    @ConfigDoc(value = "Upward speed a hit creature is thrown with, in blocks per tick.", impact = "Higher values toss creatures higher.")
    double shoveLift = 0.35D;
    @ConfigDoc(value = "Ticks between speed top-ups for players without the client mod.", impact = "Lower values hold the line tighter but send more updates.")
    int carryEveryTicks = 4;
    @ConfigDoc(value = "Least downward look, in degrees, that counts a click on air as a click on the ground.", impact = "Lower values let shallower looks slam.")
    float airClickPitch = 45F;
  }
}
