package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.seaborne.SeaborneKit;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Agility leading Seaborne, second ability: an air dash soon after your thrown trident strikes rides the throw's line
 * to the strike point, and landing there hits every creature close by with the trident's damage again, calling Storm
 * Strike's lightning onto the creature it struck while you are wet. The dash's air charge comes back.
 */
public final class HarpoonLeap extends PairAbility<HarpoonLeap.Config> {
  public static final Id CUE = Id.adapt("agility/harpoon_leap");
  private static final Id OWNER = Id.adapt("agility/harpoon_leap");
  private static final double FEET_LIFT = 0.1D;
  private final Map<UUID, Strike> strikes = playerState();
  private final Map<UUID, Leap> leaps = playerState();
  private final Consumer<AgilityDash.DashStart> listener = this::dashed;

  public HarpoonLeap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lightning_rod"));
    requires(AgilityAirDash.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    AgilityDash.onDash(OWNER, listener);
  }

  @Override
  public void unregister() {
    AgilityDash.removeDashListener(OWNER, listener);
    strikes.clear();
    leaps.clear();
    super.unregister();
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0) {
      cancel(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    cancel(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    cancel(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    cancel(e.player());
  }

  private void cancel(PlayerRef player) {
    strikes.remove(player.uuid());
    leaps.remove(player.uuid());
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef thrower = SeaborneKit.thrower(e.projectile());
    if (thrower == null || !thrower.isOnline() || thrower.isDead() || getActiveLevel(thrower) <= 0) {
      return;
    }
    LivingRef struck = e.hitEntity() instanceof LivingRef living ? living : null;
    if (struck == null && e.hitBlock() == null || struck != null && !mayStrike(thrower, struck)) {
      return;
    }
    Loc at = struck != null ? struck.location() : e.projectile().location();
    UUID id = thrower.uuid();
    UUID projectile = e.projectile().uuid();
    strikes.put(id, new Strike(projectile, at, struck, AgilityMoves.now(), getConfig().tridentDamage));
    AdaptApi.scheduler().runEntity(thrower, () -> strikes.computeIfPresent(id,
        (UUID key, Strike current) -> current.projectile.equals(projectile) ? null : current), getConfig().windowTicks + 1L);
  }

  /** The real damage of the throw, read when the trident's hit lands, replaces the default the strike started with. */
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef thrower = SeaborneKit.thrower(e.damager());
    Strike strike = thrower == null ? null : strikes.get(thrower.uuid());
    if (strike == null || strike.struck == null || !strike.struck.uuid().equals(e.entity().uuid())
        || !strike.projectile.equals(e.damager().uuid())) {
      return;
    }
    if (e.isCancelled() || !Double.isFinite(e.damage()) || e.damage() <= 0D) {
      strikes.remove(thrower.uuid(), strike);
    } else {
      strikes.replace(thrower.uuid(), strike, new Strike(strike.projectile, strike.at, strike.struck, strike.tick, e.damage()));
    }
  }

  private void dashed(AgilityDash.DashStart start) {
    PlayerRef player = start.player();
    Strike strike = strikes.get(player.uuid());
    if (!isRuntimeRegistered() || strike == null || leaps.containsKey(player.uuid()) || !player.isOnline() || player.isDead()) {
      return;
    }
    if (start.tick() < strike.tick || start.tick() - strike.tick > getConfig().windowTicks) {
      return;
    }
    if (getActiveLevel(player) > 0 && fire(player, strike.struck, strike.at, false, strike)) {
      strikes.remove(player.uuid(), strike);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Strike strike = context(Strike.class);
    PlayerRef player = use.player();
    Loc origin = player.location();
    if (strike == null || !origin.sameWorld(strike.at)) {
      return Outcome.MISSED;
    }
    Vec3 from = origin.position().add(0D, FEET_LIFT, 0D);
    Vec3 span = strike.at.position().add(0D, FEET_LIFT, 0D).subtract(from);
    double length = span.length();
    if (length < getConfig().arriveRadius || length > byLevel(getConfig().rangeByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Vec3 unit = span.multiply(1D / length);
    BlockHit wall = origin.world().rayTraceBlockHit(from, unit, length, false);
    // A block impact can be just inside its own face. A wall on the way is not the marked block.
    if (wall != null && (strike.struck != null || wall.position().distance(strike.at.position()) > getConfig().arriveRadius)) {
      return Outcome.MISSED;
    }
    Vec3 stop = wall == null ? strike.at.position() : wall.position().subtract(unit.multiply(getConfig().wallGap));
    Loc arrival = RiftBlink.admitPredicted(this, player, origin, new Loc(origin.world(), stop.x(), stop.y(), stop.z(),
        origin.yaw(), origin.pitch()));
    if (arrival == null || arrival.position().distance(stop) > getConfig().arriveRadius) {
      return Outcome.MISSED;
    }
    Vec3 path = arrival.position().subtract(origin.position());
    if (path.length() <= getConfig().arriveRadius || path.length() > byLevel(getConfig().rangeByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Leap leap = new Leap(arrival.position(), strike, use.level());
    leaps.put(player.uuid(), leap);
    if (!push(player, leap, path)) {
      leaps.remove(player.uuid(), leap);
      return Outcome.MISSED;
    }
    AgilityMoves.refundAirCharges(player, 1);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    FxCue ride = new FxCue(CUE, AgilityMoves.args(this).flag("arrive", false).vector("path", path).build());
    cue(origin, ride, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.BUBBLE, 8, path.x() / 2D, path.y() / 2D, path.z() / 2D, 0.1D, 0D)
        .sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.7F, 1.2F));
    return Outcome.QUIET;
  }

  private boolean push(PlayerRef player, Leap leap, Vec3 left) {
    Vec3 velocity = left.normalize().multiply(Math.min(left.length(), getConfig().leapSpeed));
    Loc from = player.location();
    if (!clearStep(player, from, velocity)
        || !AdaptApi.scheduler().runEntity(player, () -> follow(player, leap), 1L)) {
      return false;
    }
    MotionPush.velocity(player, velocity);
    return true;
  }

  private boolean clearStep(PlayerRef player, Loc from, Vec3 velocity) {
    double distance = velocity.length();
    if (!Double.isFinite(distance) || distance <= 0D) {
      return false;
    }
    Vec3 direction = velocity.normalize();
    if (from.world().rayTraceBlockHit(from.position().add(0D, FEET_LIFT, 0D), direction, distance, false) != null
        || from.world().rayTraceBlockHit(player.eyeLocation().position(), direction, distance, false) != null) {
      return false;
    }
    // A step can cross a protected block even when both endpoints are accessible.
    int samples = (int) Math.ceil(distance * 2D);
    for (int step = 1; step <= samples; step++) {
      Vec3 offset = velocity.multiply((double) step / samples);
      Loc next = from.add(offset.x(), offset.y(), offset.z());
      if (!canInteract(player, next) || !checkRegion(player, next)) {
        return false;
      }
    }
    return true;
  }

  private void follow(PlayerRef player, Leap leap) {
    if (leaps.get(player.uuid()) != leap || !isRuntimeRegistered() || !player.isOnline() || player.isDead()
        || player.vehicle() != null || !player.location().sameWorld(leap.strike.at) || getActiveLevel(player) <= 0
        || !requirementsMet(player)) {
      leaps.remove(player.uuid(), leap);
      return;
    }
    leap.ticks++;
    Vec3 left = leap.stop.subtract(player.location().position());
    if (left.length() <= getConfig().arriveRadius) {
      if (leaps.remove(player.uuid(), leap)) {
        MotionPush.velocity(player, Vec3.ZERO);
        if (canInteract(player, player.location()) && checkRegion(player, player.location())) {
          land(player, leap);
        }
      }
    } else if (leap.ticks >= getConfig().maxLeapTicks || !push(player, leap, left)) {
      if (leaps.remove(player.uuid(), leap)) {
        MotionPush.velocity(player, Vec3.ZERO);
      }
    }
  }

  private boolean mayStrike(PlayerRef player, LivingRef target) {
    return (target instanceof PlayerRef || !TargetRules.claimed(target))
        && TargetRules.harmable(this, player, target) && getActiveDamageLevel(player, target) > 0;
  }

  private void land(PlayerRef player, Leap leap) {
    player.setFallDistance(0F);
    Loc at = player.location();
    double radius = byLevel(getConfig().radiusByLevel, leap.level);
    boolean wet = SeaborneWet.isWet(player);
    LivingRef struck = leap.strike.struck;
    for (LivingRef target : SeaborneKit.around(player, at, radius)) {
      if (!mayStrike(player, target) || !player.hasLineOfSight(target)) {
        continue;
      }
      AbilityDamage.deal(target, leap.strike.damage, player);
      if (wet && struck != null && target.uuid().equals(struck.uuid()) && !target.isDead()
          && (!(target instanceof PlayerRef other) || SeaborneWet.isInThunderstorm(other))) {
        SeaborneStormStrike storm = SeaborneKit.storm();
        if (storm != null) {
          storm.strikeAt(player, target);
        }
      }
    }
    FxCue cue = new FxCue(CUE, AgilityMoves.args(this).flag("arrive", true).number("radius", radius).flag("wet", wet)
        .build());
    cue(at, cue, FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.SPLASH, 16, radius / 2D)
        .sound(Sounds.ITEM_TRIDENT_HIT, 0.9F, 1.0F));
  }

  /** Where the player's last thrown trident struck, what it struck, the tick and the damage it dealt. */
  private record Strike(UUID projectile, Loc at, @Nullable LivingRef struck, long tick, double damage) {
  }

  /** A leap in flight toward {@code stop}. */
  private static final class Leap {
    private final Vec3 stop;
    private final Strike strike;
    private final int level;
    private int ticks;

    private Leap(Vec3 stop, Strike strike, int level) {
      this.stop = stop;
      this.strike = strike;
      this.level = level;
    }
  }

  @ConfigDescription("An air dash right after your trident strikes rides its line to the strike point and hits everything there again.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks after the trident strikes in which an air dash rides its line.", impact = "Higher values give more time to dash.")
    long windowTicks = 30L;
    @ConfigDoc(value = "Farthest strike point the leap reaches at levels 1, 2 and 3, in blocks.", impact = "Higher values ride longer throws.")
    double[] rangeByLevel = {24D, 32D, 40D};
    @ConfigDoc(value = "Radius around the landing that takes the trident's damage again at levels 1, 2 and 3, in blocks.", impact = "Higher values hit more creatures.")
    double[] radiusByLevel = {2.0D, 2.5D, 3.0D};
    @ConfigDoc(value = "Damage of the landing when the throw's own damage was not seen, as a thrown trident deals.", impact = "Higher values hit harder after a block strike.")
    double tridentDamage = 8D;
    @ConfigDoc(value = "Speed of the leap along the line, in blocks per tick.", impact = "Higher values arrive sooner.")
    double leapSpeed = 1.6D;
    @ConfigDoc(value = "Distance from the strike point that counts as arrived, in blocks.", impact = "Higher values land sooner.")
    double arriveRadius = 1D;
    @ConfigDoc(value = "Gap kept before the first solid block on the line, in blocks.", impact = "Higher values stop further from walls.")
    double wallGap = 0.6D;
    @ConfigDoc(value = "Ticks a leap may fly before an interrupted attempt ends without a hit.", impact = "Higher values allow slower leaps.")
    int maxLeapTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
