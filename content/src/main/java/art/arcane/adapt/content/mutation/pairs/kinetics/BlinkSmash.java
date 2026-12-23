package art.arcane.adapt.content.mutation.pairs.kinetics;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.rift.RiftBlinkShifts;
import art.arcane.adapt.content.mutation.pairs.rift.RiftMoves;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Kinetics leading Rift, first ability: a Rift Blink at a creature with a mace in hand lands right above it, already
 * diving, and the first mace hit soon after counts as a smash from at least a set fall.
 */
public final class BlinkSmash extends PairAbility<BlinkSmash.Config> {
  private static final Id CUE = Id.adapt("kinetics/blink_smash");

  private final Map<UUID, Aim> aims = playerState();
  private final Map<UUID, Dive> dives = playerState();

  public BlinkSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
    RiftBlink.target(getId(), this::aim);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().minFallByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 1), 3);
  }

  /** Where the predicted blink lands while a creature is faced in range with a mace in hand, else null. */
  @Nullable Loc aim(PlayerRef p) {
    Aim found = find(p);
    if (found == null) {
      aims.remove(p.uuid());
      return null;
    }
    aims.put(p.uuid(), found);
    return found.arrival();
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerTeleportEvent e) {
    PlayerRef p = e.player();
    if (!RiftBlinkShifts.blinked(e) || getActiveLevel(p) <= 0) {
      return;
    }
    Aim aim = RiftMoves.predicted(e) ? landed(p, e) : find(p);
    if (aim != null) {
      fire(p, aim.target(), aim.arrival(), false, new Blink(e, aim));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrePlayerAttackEntityEvent e) {
    arm(e.player());
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef p && e.entity() instanceof LivingRef) {
      arm(p);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef p && e.entity() instanceof LivingRef) {
      dives.remove(p.uuid());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Blink blink = context(Blink.class);
    if (blink == null) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    PlayerTeleportEvent e = blink.event();
    Loc origin = RiftMoves.from(e);
    if (!RiftMoves.predicted(e) && !RiftBlinkShifts.redirect(this, e, blink.aim().arrival())) {
      return Outcome.MISSED;
    }
    Loc arrival = e.to();
    Config c = getConfig();
    int level = use.level();
    dives.put(p.uuid(), new Dive(byLevel(c.minFallByLevel, level), AdaptApi.clock().tick() + c.windowTicks));
    AdaptApi.scheduler().runEntity(p, () -> {
      if (p.isOnline() && !p.isDead()) {
        p.setVelocity(new Vec3(0D, -c.diveSpeed, 0D));
        steer(p, blink.aim());
      }
    }, 1L);
    Vec3 offset = arrival.position().subtract(origin.position());
    cue(origin.add(0D, 1D, 0D), new FxCue(CUE, KineticsKit.args(this).number("dx", offset.x()).number("dy", offset.y())
        .number("dz", offset.z()).number("drop", arrival.y() - blink.aim().target().location().y()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .burst(Particles.REVERSE_PORTAL, 12, 0.5D)
        .line(Particles.PORTAL, offset.x(), offset.y() - 1D, offset.z(), 14)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.8F, 0.6F));
    HudStatus.cooldown(p, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  private @Nullable Aim landed(PlayerRef p, PlayerTeleportEvent e) {
    Aim aim = aims.get(p.uuid());
    return aim != null && e.to().sameWorld(aim.arrival()) && e.to().distance(aim.arrival()) <= getConfig().landingTolerance
        ? aim : null;
  }

  private @Nullable Aim find(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level <= 0 || !holdsMace(p) || !readyToFire(p)) {
      return null;
    }
    Loc eye = p.eyeLocation();
    RayHit ray = p.world().rayTrace(eye.position(), eye.direction(), byLevel(getConfig().rangeByLevel, level), false, 0.4D,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(p.uuid()));
    if (ray == null || !(ray.entity() instanceof LivingRef target) || !target.isValid() || target.isDead()
        || !canDamageTarget(p, target)
        || !RiftBlinkPath.hasClearSight(eye, target.location().add(0D, target.height() * 0.5D, 0D))) {
      return null;
    }
    Loc arrival = target.location().add(0D, Math.max(getConfig().arrivalHeight, target.height() + getConfig().headroom), 0D)
        .withRotation(p.location().yaw(), p.location().pitch());
    return RiftBlinkPath.isSafeDestination(arrival, p.height()) && canInteract(p, arrival) && checkRegion(p, arrival)
        ? new Aim(target, arrival) : null;
  }

  private void arm(PlayerRef p) {
    Dive dive = dives.get(p.uuid());
    if (dive == null) {
      return;
    }
    if (AdaptApi.clock().tick() > dive.until() || getActiveLevel(p) <= 0 || !holdsMace(p)) {
      dives.remove(p.uuid());
      return;
    }
    MaceSmash.forceHeight(p, dive.minFall());
  }

  /** Keeps the dive on the creature's place, within a few blocks of where the blink landed. */
  private void steer(PlayerRef p, Aim aim) {
    Config c = getConfig();
    Vec3 landed = p.location().position();
    AtomicInteger age = new AtomicInteger();
    AtomicReference<TaskHandle> handle = new AtomicReference<>();
    handle.set(AdaptApi.scheduler().repeatEntity(p, () -> {
      LivingRef target = aim.target();
      Loc at = p.location();
      if (!isRuntimeRegistered() || !p.isOnline() || p.isDead() || age.incrementAndGet() > c.steerTicks || p.isOnGround()
          || !target.isValid() || target.isDead() || !target.location().sameWorld(at)) {
        stop(handle);
        return;
      }
      Vec3 drift = target.location().position().subtract(landed).withY(0D);
      double length = drift.length();
      Vec3 goal = landed.add(length > c.maxSteer && length > 0D ? drift.multiply(c.maxSteer / length) : drift);
      Vec3 velocity = p.velocity();
      double left = Math.max(1D, KineticsKit.flightTicks(velocity.y(), at.y(), target.location().y()));
      p.setVelocity(new Vec3((goal.x() - at.x()) / left, velocity.y(), (goal.z() - at.z()) / left));
    }, 1L, 1L, () -> stop(handle)));
  }

  private static void stop(AtomicReference<TaskHandle> handle) {
    TaskHandle task = handle.get();
    if (task != null) {
      task.cancel();
    }
  }

  private static boolean holdsMace(PlayerRef p) {
    ItemRef hand = p.inventory().mainHand();
    return hand != null && !hand.isEmpty() && ItemKinds.isMace(hand);
  }

  private record Aim(LivingRef target, Loc arrival) {
  }

  private record Blink(PlayerTeleportEvent event, Aim aim) {
  }

  private record Dive(double minFall, long until) {
  }

  @ConfigDescription("A Rift Blink at a creature with a mace in hand lands above it, diving, and the next mace hit counts as a smash from a minimum fall.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest creature the blink targets at levels 1, 2 and 3, in blocks.", impact = "Higher values blink to creatures from further away.")
    double[] rangeByLevel = {16D, 20D, 24D};
    @ConfigDoc(value = "Least fall the next mace hit counts as at levels 1, 2 and 3, in blocks.", impact = "Higher values make the dive smash harder.")
    double[] minFallByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "How far above the creature's feet the blink lands, in blocks.", impact = "Higher values give a longer dive.")
    double arrivalHeight = 3D;
    @ConfigDoc(value = "Least room kept above the creature's head for tall creatures, in blocks.", impact = "Higher values land further above tall creatures.")
    double headroom = 1D;
    @ConfigDoc(value = "Downward speed given on arrival, in blocks per tick.", impact = "Higher values drop faster.")
    double diveSpeed = 1.1D;
    @ConfigDoc(value = "Farthest the dive follows a moving creature, in blocks.", impact = "Higher values catch creatures that run.")
    double maxSteer = 2D;
    @ConfigDoc(value = "Longest the dive steers, in ticks.", impact = "Higher values steer a slow fall longer.")
    int steerTicks = 20;
    @ConfigDoc(value = "Time the mace hit counts as a smash after arriving, in ticks.", impact = "Higher values leave longer to strike.")
    long windowTicks = 20L;
    @ConfigDoc(value = "How far a predicted blink may land from the aimed spot and still count, in blocks.", impact = "Higher values accept blinks the client rounded further.")
    double landingTolerance = 1.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 5_000L};
    }
  }
}
