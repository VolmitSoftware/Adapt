package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Agility, first ability: a Skyrunner air dash started while looking at a creature curves onto it, and
 * the next melee hit on it opens Apex Predator's ramp part built and gives back a mid-air charge.
 */
public final class Skyfang extends PairAbility<Skyfang.Config> {
  private static final Id SWOOP = Id.minecraft("entity.phantom.swoop");
  /** How often an airborne player's aim is read and sent to the dash kernel: every other tick. */
  private static final long AIM_MILLIS = 100L;
  private final Map<UUID, UUID> aimed = playerState();
  private final Map<UUID, Dive> dives = playerState();
  private Subscription dashHook = Subscription.NONE;

  public Skyfang(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
    requires(Skyrunner.ID, ApexPredator.ID);
    setInterval(AIM_MILLIS);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().rampShareByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    dashHook = Skyrunner.onDash(this::dashed);
  }

  @Override
  public void unregister() {
    dashHook.cancel();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> aim(player));
      }
    }
  }

  /**
   * Keeps the predicted dash kernel pointed at the creature the airborne player looks at, so the dash curves from its
   * first tick; clears it when nothing qualifies.
   */
  void aim(PlayerRef player) {
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    boolean armed = getActiveLevel(player) > 0 && !player.isOnGround() && sky != null
        && sky.charges.getOrDefault(player.uuid(), 0) > 0 && readyToFire(player);
    LivingRef prey = armed ? prey(player, getActiveLevel(player)) : null;
    if (prey == null) {
      if (aimed.remove(player.uuid()) != null) {
        AgilityDash.homeOn(player, null);
      }
      return;
    }
    aimed.put(player.uuid(), prey.uuid());
    AgilityDash.homeOn(player, new AgilityDash.Homing(prey.location().position(), getConfig().turnRadiansPerTick,
        getConfig().stopReach, getConfig().homingTicks));
  }

  /** The nearest creature in the look cone, in reach and sight, that the player may hit and may arrive beside. */
  @Nullable LivingRef prey(PlayerRef player, int level) {
    double reach = byLevel(getConfig().reachByLevel, level);
    Vec3 eye = player.eyeLocation().position();
    Vec3 look = player.location().direction().normalize();
    double cosine = Math.cos(Math.toRadians(getConfig().coneDegrees));
    LivingRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (!(entity instanceof LivingRef living) || living.uuid().equals(player.uuid()) || living.isDead()) {
        continue;
      }
      Vec3 to = living.location().position().add(0D, living.height() * 0.5D, 0D).subtract(eye);
      double distance = to.length();
      if (distance > reach || distance < 1.0E-3D || to.multiply(1D / distance).dot(look) < cosine
          || distance >= bestDistance || !player.hasLineOfSight(living) || !TargetRules.harmable(this, player, living)
          || arrival(player, living) == null) {
        continue;
      }
      best = living;
      bestDistance = distance;
    }
    return best;
  }

  /** Where the dive stops beside {@code prey}, admitted by claims, regions and the border; null when refused. */
  private @Nullable Loc arrival(PlayerRef player, LivingRef prey) {
    Loc from = player.location();
    Vec3 back = from.position().subtract(prey.location().position()).withY(0D);
    Vec3 offset = back.lengthSquared() < 1.0E-6D ? Vec3.ZERO : back.normalize().multiply(getConfig().stopReach);
    Loc arrival = prey.location().add(offset).withRotation(from.yaw(), from.pitch());
    return RiftBlink.admitPredicted(this, player, from, arrival);
  }

  /** A Skyrunner air dash started: fires the dive when the player was aimed at a creature still in the cone. */
  void dashed(PlayerRef player) {
    aimed.remove(player.uuid());
    int level = getActiveLevel(player);
    LivingRef prey = level > 0 ? prey(player, level) : null;
    if (prey != null) {
      fire(player, prey, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef prey)) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    dives.put(player.uuid(), new Dive(prey.uuid(), now + getConfig().homingTicks * 50L + getConfig().hitWindowMillis));
    AgilityDash.homeOn(player, null);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    if (!MotionGrant.of(AgilityMotionIds.KERNEL_SKYRUNNER).granted(player.uuid())) {
      for (int tick = 1; tick <= getConfig().homingTicks; tick++) {
        AdaptApi.scheduler().runEntity(player, () -> steer(player, prey), tick);
      }
    }
    Vec3 mid = prey.location().position().add(0D, prey.height() * 0.5D, 0D);
    cue(player, new FxCue(HunterPairCues.SKYFANG_DIVE, FxArgs.builder().vector("prey", mid).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .burst(Particles.CLOUD, 4, 0.25D)
            .sound(SWOOP, 0.6F, 0.7F));
    addStat(player, "hunter.skyfang.dives", 1);
    return Outcome.QUIET;
  }

  /** Server dash only: bends the dash toward the prey one tick at a time until it is in reach or the dash is spent. */
  private void steer(PlayerRef player, LivingRef prey) {
    if (!player.isOnline() || player.isOnGround() || !prey.isValid() || prey.isDead()) {
      return;
    }
    Vec3 to = prey.location().position().subtract(player.location().position()).withY(0D);
    Vec3 velocity = player.velocity();
    double speed = Math.hypot(velocity.x(), velocity.z());
    if (to.length() <= getConfig().stopReach || speed < 1.0E-3D) {
      return;
    }
    Vec3 heading = to.normalize().multiply(speed);
    player.setVelocity(new Vec3(heading.x(), velocity.y(), heading.z()));
  }

  /** Before Apex Predator counts the hit: the dive's first hit on its prey opens the ramp part built. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.LOW)
  public void open(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Dive dive = dives.get(player.uuid());
    if (dive == null || !dive.prey().equals(e.entity().uuid()) || System.currentTimeMillis() > dive.until()
        || dive.opened() || getActiveLevel(player) <= 0) {
      return;
    }
    ApexPredator apex = HunterKit.apex(player);
    if (apex == null) {
      return;
    }
    if (e.entity() instanceof PlayerRef) {
      HunterRamp.raise(player, e.entity(), getConfig().playerStacks);
    } else {
      int cap = apex.getRampCap(apex.getActiveLevel(player));
      int opened = (int) Math.ceil(cap * byLevel(getConfig().rampShareByLevel, getActiveLevel(player)) - 1.0E-9D);
      HunterRamp.openAt(player, e.entity(), opened - 1);
    }
    dives.put(player.uuid(), dive.open());
  }

  /** After the hit landed: the dive is spent, and a creature hit gives back a mid-air charge. */
  @Handle(priority = EventPriority.MONITOR)
  public void landed(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Dive dive = dives.get(player.uuid());
    if (dive == null || !dive.opened() || !dive.prey().equals(e.entity().uuid())) {
      return;
    }
    dives.remove(player.uuid());
    if (e.isCancelled()) {
      return;
    }
    boolean refunded = false;
    if (!(e.entity() instanceof PlayerRef)) {
      Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
      refunded = sky != null && sky.refundCharge(player);
    }
    EntityRef prey = e.entity();
    Loc contact = FxAnchors.contact(prey, player.location());
    cue(contact, new FxCue(HunterPairCues.SKYFANG_STRIKE, FxArgs.builder()
            .vector("direction", prey.location().position().subtract(player.location().position()))
            .flag("refund", refunded).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.DAMAGE_INDICATOR, 3, 0D, 0D, 0D, 0.2D, 0.1D)
            .particle(Particles.SWEEP_ATTACK, 1, 0D, 0D, 0D, 0D, 0D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.8F, 1.0F));
    addStat(player, "hunter.skyfang.strikes", 1);
  }

  private record Dive(UUID prey, long until, boolean opened) {
    Dive(UUID prey, long until) {
      this(prey, until, false);
    }

    Dive open() {
      return new Dive(prey, until, true);
    }
  }

  @ConfigDescription("A Skyrunner air dash at a creature dives onto it; the next hit opens Apex Predator's ramp part built and gives back a mid-air charge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Half-angle of the look cone a creature must be in, in degrees.", impact = "Higher values lock on with looser aim.")
    double coneDegrees = 25D;
    @ConfigDoc(value = "Farthest creature a dive locks onto at levels 1, 2 and 3, in blocks.", impact = "Higher values dive from farther away.")
    double[] reachByLevel = {10D, 12D, 14D};
    @ConfigDoc(value = "Share of Apex Predator's ramp cap the dive's hit opens with at levels 1, 2 and 3.", impact = "Higher values open the ramp further.")
    double[] rampShareByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Time after the dive ends in which the hit still counts, in milliseconds.", impact = "Higher values forgive a later swing.")
    long hitWindowMillis = 1_000L;
    @ConfigDoc(value = "Stacks the dive's hit adds against a player instead of the share.", impact = "Higher values make dives on players open harder.")
    int playerStacks = 2;
    @ConfigDoc(value = "Ticks the dash keeps curving toward the creature.", impact = "Higher values track a moving creature longer.")
    int homingTicks = 10;
    @ConfigDoc(value = "Most the dash turns toward the creature each tick, in radians.", impact = "Higher values curve harder.")
    double turnRadiansPerTick = 0.35D;
    @ConfigDoc(value = "Distance from the creature at which the dive stops, in blocks.", impact = "Higher values stop the dive farther out.")
    double stopReach = 1.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{5_000L, 4_000L, 3_000L};
    }
  }
}
