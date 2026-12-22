package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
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
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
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
 * Agility leading Hunter, first ability: the last creature you hit is your quarry. Sprinting at it holds Slipstream at
 * top speed, air dashes aimed near it bend onto it, a dash that ends in a hit gives its charge back a few times per
 * jump, and Apex Predator's ramp on it does not decay while you stay close.
 */
public final class RunItDown extends PairAbility<RunItDown.Config> {
  private static final Id CUE_LINE = Id.adapt("agility/run_it_down");
  private static final Id REFUNDS = Id.adapt("agility/run_it_down/refunds");
  private static final long FOLLOW_MILLIS = 100L;
  private static final long TICK_MILLIS = 50L;
  private final Map<UUID, Quarry> quarries = playerState();
  private final Map<UUID, Dash> dashes = playerState();
  private final Map<UUID, UUID> aimed = playerState();
  private final Map<UUID, Line> lines = playerState();
  private Subscription dashHook = Subscription.NONE;

  public RunItDown(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_boots"));
    setInterval(FOLLOW_MILLIS);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().refundsPerAirtimeByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().rampHoldMillisByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().markMillis, 0), 3);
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
    for (Line line : lines.values()) {
      line.attach().end();
    }
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> follow(player));
      }
    }
  }

  /** Any creature the player hits becomes the quarry; a dash that ends in a hit on it gives its charge back. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.causingEntity() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || getActiveLevel(player) <= 0 || target.uuid().equals(player.uuid())) {
      return;
    }
    Quarry quarry = quarries.get(player.uuid());
    boolean onQuarry = quarry != null && quarry.id().equals(target.uuid());
    if (onQuarry) {
      quarry.touch(AgilityMoves.now());
    } else {
      fire(player, target, target.location(), false, e);
    }
    if (onQuarry && e.cause() == DamageCause.ENTITY_ATTACK) {
      refund(player, target);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    return mark(use.player(), target) ? Outcome.QUIET : Outcome.MISSED;
  }

  /** Makes {@code target} the player's quarry for the mark time; false for the player, an ally or without the ability. */
  public boolean mark(PlayerRef player, LivingRef target) {
    if (getActiveLevel(player) <= 0 || target.uuid().equals(player.uuid()) || TargetRules.isAlly(player, target)) {
      return false;
    }
    Quarry previous = quarries.put(player.uuid(), new Quarry(target, AgilityMoves.now()));
    if (previous == null || !previous.id().equals(target.uuid())) {
      dropAim(player);
      markCue(player, target);
      addStat(player, "agility.run_it_down.marks", 1);
    }
    return true;
  }

  /** The creature the player is chasing, or null when none is marked or the mark ran out. */
  @Nullable LivingRef quarry(PlayerRef player) {
    Quarry quarry = live(player);
    return quarry == null ? null : quarry.ref();
  }

  private @Nullable Quarry live(PlayerRef player) {
    Quarry quarry = quarries.get(player.uuid());
    if (quarry == null) {
      return null;
    }
    LivingRef ref = quarry.ref();
    if (!ref.isValid() || ref.isDead() || AgilityMoves.now() - quarry.lastHitTick() > getConfig().markMillis / TICK_MILLIS
        || ref.location().distanceSquared(player.location()) > getConfig().dropBlocks * getConfig().dropBlocks) {
      quarries.remove(player.uuid());
      return null;
    }
    return quarry;
  }

  /** One follow step: chase speed, the line, the ramp hold and the dash aim. */
  void follow(PlayerRef player) {
    int level = getActiveLevel(player);
    Quarry quarry = level > 0 ? live(player) : null;
    if (quarry == null) {
      dropAim(player);
      endLine(player.uuid());
      return;
    }
    LivingRef prey = quarry.ref();
    double distance = Math.sqrt(prey.location().distanceSquared(player.location()));
    boolean near = distance <= getConfig().followBlocks;
    boolean chasing = near && player.isSprinting() && player.vehicle() == null
        && flatAngle(player, prey) <= getConfig().chaseDegrees;
    chase(player, prey, chasing);
    if (near) {
      holdRamp(player, quarry, level);
    }
    aim(player, prey, near);
  }

  private void chase(PlayerRef player, LivingRef prey, boolean chasing) {
    if (!chasing) {
      endLine(player.uuid());
      return;
    }
    Slipstream stream = AgilityMoves.slipstream();
    if (AgilityMoves.level(stream, player) > 0) {
      stream.fill(player.uuid(), getConfig().chaseHoldMillis);
    }
    Line line = lines.get(player.uuid());
    if (line == null) {
      FxAttach attach = Fx.attachOwn(this, player, lineCue(prey), FxKind.AESTHETIC);
      lines.put(player.uuid(), new Line(attach, prey.uuid()));
      if (!attach.active()) {
        trace(player, prey);
      }
    } else if (!line.target().equals(prey.uuid())) {
      line.attach().update(lineCue(prey).args());
      lines.put(player.uuid(), new Line(line.attach(), prey.uuid()));
    } else if (!line.attach().active()) {
      trace(player, prey);
    }
  }

  private FxCue lineCue(LivingRef prey) {
    return new FxCue(CUE_LINE, AgilityMoves.args(this).entity("target", prey.uuid()).build());
  }

  /** The plain tier's line: red dust at three points between the runner and the quarry, for the runner only. */
  private void trace(PlayerRef player, LivingRef prey) {
    Vec3 span = prey.location().position().add(0D, prey.height() * 0.5D, 0D)
        .subtract(player.location().position().add(0D, 1D, 0D));
    for (int step = 1; step <= 3; step++) {
      fx(player.location().add(0D, 1D, 0D).add(span.multiply(step / 4D)), FxPriority.TRAIL, FxKind.AESTHETIC, player)
          .only(player).particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), 1, 0D, 0D, 0D, 0D, 0D);
    }
  }

  private void endLine(UUID player) {
    Line line = lines.remove(player);
    if (line != null) {
      line.attach().end();
    }
  }

  private void holdRamp(PlayerRef player, Quarry quarry, int level) {
    double share = quarry.ref() instanceof PlayerRef ? getConfig().playerHoldShare : 1D;
    long hold = (long) (byLevel(getConfig().rampHoldMillisByLevel, level) * share);
    if ((AgilityMoves.now() - quarry.lastHitTick()) * TICK_MILLIS <= hold) {
      HunterRamp.holdDecay(player, quarry.id(), System.currentTimeMillis() + getConfig().holdPulseMillis);
    }
  }

  /** Keeps the dash kernel pointed at the quarry while the player hangs in the air looking close enough to it. */
  private void aim(PlayerRef player, LivingRef prey, boolean near) {
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    boolean human = prey instanceof PlayerRef;
    double cone = human ? getConfig().playerBendDegrees : getConfig().bendDegrees;
    boolean armed = near && !player.isOnGround() && sky != null && sky.charges.getOrDefault(player.uuid(), 0) > 0
        && flatAngle(player, prey) <= cone && player.hasLineOfSight(prey) && TargetRules.harmable(this, player, prey);
    if (!armed) {
      dropAim(player);
      return;
    }
    aimed.put(player.uuid(), prey.uuid());
    AgilityDash.homeOn(player, new AgilityDash.Homing(prey.location().position(), turnPerTick(human),
        human ? 0D : getConfig().meleeReach, getConfig().homingTicks));
  }

  private double turnPerTick(boolean human) {
    return human ? Math.toRadians(getConfig().playerBendDegrees) / Math.max(1, getConfig().homingTicks)
        : getConfig().turnRadiansPerTick;
  }

  private void dropAim(PlayerRef player) {
    if (aimed.remove(player.uuid()) != null) {
      AgilityDash.homeOn(player, null);
    }
  }

  /** A Skyrunner air dash started: remembers it for the refund and, without the dash kernel, bends it by hand. */
  void dashed(PlayerRef player) {
    UUID homed = aimed.remove(player.uuid());
    if (getActiveLevel(player) <= 0) {
      return;
    }
    dashes.put(player.uuid(), new Dash(AgilityMoves.now()));
    if (homed == null) {
      return;
    }
    AgilityDash.homeOn(player, null);
    Quarry quarry = quarries.get(player.uuid());
    if (quarry != null && quarry.id().equals(homed) && !MotionGrant.of(AgilityMotionIds.KERNEL_SKYRUNNER).granted(player.uuid())) {
      boolean human = quarry.ref() instanceof PlayerRef;
      double[] budget = {human ? Math.toRadians(getConfig().playerBendDegrees) : Math.PI};
      for (int tick = 1; tick <= getConfig().homingTicks; tick++) {
        AdaptApi.scheduler().runEntity(player, () -> steer(player, quarry.ref(), human, budget), tick);
      }
    }
  }

  /** Server dash only: turns the dash toward the quarry a little each tick, never past the bend budget. */
  private void steer(PlayerRef player, LivingRef prey, boolean human, double[] budget) {
    if (!player.isOnline() || player.isOnGround() || !prey.isValid() || prey.isDead() || budget[0] <= 0D) {
      return;
    }
    Vec3 to = prey.location().position().subtract(player.location().position()).withY(0D);
    Vec3 velocity = player.velocity();
    double speed = Math.hypot(velocity.x(), velocity.z());
    if (speed < 1.0E-3D || (!human && to.length() <= getConfig().meleeReach)) {
      return;
    }
    double heading = Math.atan2(velocity.z(), velocity.x());
    double diff = Math.atan2(Math.sin(Math.atan2(to.z(), to.x()) - heading), Math.cos(Math.atan2(to.z(), to.x()) - heading));
    double step = Math.signum(diff) * Math.min(Math.abs(diff), Math.min(turnPerTick(human), budget[0]));
    budget[0] -= Math.abs(step);
    player.setVelocity(new Vec3(Math.cos(heading + step) * speed, velocity.y(), Math.sin(heading + step) * speed));
  }

  /** A melee hit on the quarry soon after a dash gives the dash's charge back, up to the airtime limit. */
  private void refund(PlayerRef player, LivingRef target) {
    Dash dash = dashes.get(player.uuid());
    Quarry quarry = quarries.get(player.uuid());
    if (dash == null || quarry == null || !quarry.id().equals(target.uuid()) || player.isOnGround()) {
      return;
    }
    if (AgilityMoves.now() - dash.tick() > getConfig().refundWindowTicks) {
      dashes.remove(player.uuid());
      return;
    }
    int most = byLevel(getConfig().refundsPerAirtimeByLevel, getActiveLevel(player));
    if (AgilityMoves.Airtime.count(player, REFUNDS) >= most || !AgilityMoves.refundAirCharges(player, 1)) {
      return;
    }
    AgilityMoves.Airtime.take(player, REFUNDS, most);
    dashes.remove(player.uuid());
    addStat(player, "agility.run_it_down.refunds", 1);
  }

  private void markCue(PlayerRef player, LivingRef target) {
    Loc at = target.location().add(0D, target.height() * 0.5D, 0D);
    fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player)
        .particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.8F), 8, 0D, 0D, 0D, 0.35D, 0D)
        .sound(Sounds.ITEM_GOAT_HORN_SOUND_1, 0.5F, 1.4F);
  }

  /** The angle in degrees between the player's flat look and the flat direction to {@code prey}. */
  private static double flatAngle(PlayerRef player, LivingRef prey) {
    Vec3 look = player.location().direction().withY(0D);
    Vec3 to = prey.location().position().subtract(player.location().position()).withY(0D);
    if (look.lengthSquared() < 1.0E-6D || to.lengthSquared() < 1.0E-6D) {
      return 0D;
    }
    return Math.toDegrees(Math.acos(Math.max(-1D, Math.min(1D, look.normalize().dot(to.normalize())))));
  }

  private static final class Quarry {
    private final LivingRef ref;
    private final UUID id;
    private long lastHitTick;

    Quarry(LivingRef ref, long tick) {
      this.ref = ref;
      this.id = ref.uuid();
      this.lastHitTick = tick;
    }

    LivingRef ref() {
      return ref;
    }

    UUID id() {
      return id;
    }

    long lastHitTick() {
      return lastHitTick;
    }

    void touch(long tick) {
      lastHitTick = tick;
    }
  }

  private record Dash(long tick) {
  }

  private record Line(FxAttach attach, UUID target) {
  }

  @ConfigDescription("Your last hit creature is your quarry: you run it down at top speed, dashes bend onto it and your damage ramp on it holds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds a creature stays your quarry after you last hit it.", impact = "Higher values keep the chase alive longer.")
    long markMillis = 15_000L;
    @ConfigDoc(value = "Widest angle in degrees between your look and a creature quarry for an air dash to bend onto it.", impact = "Higher values accept looser aim.")
    double bendDegrees = 30D;
    @ConfigDoc(value = "Most a dash bends toward a player quarry, in degrees, and the widest aim that bends at all.", impact = "Higher values steer harder against players.")
    double playerBendDegrees = 8D;
    @ConfigDoc(value = "Dashes that end in a hit and give their charge back per airtime at levels 1, 2 and 3.", impact = "Higher values chain more dashes in one jump.")
    int[] refundsPerAirtimeByLevel = {1, 2, 2};
    @ConfigDoc(value = "Milliseconds your damage ramp on the quarry holds without a hit while you are near, at levels 1, 2 and 3.", impact = "Higher values keep the ramp through longer chases.")
    long[] rampHoldMillisByLevel = {6_000L, 9_000L, 12_000L};
    @ConfigDoc(value = "Share of the ramp hold you get against a player quarry.", impact = "Lower values shorten the hold against players.")
    double playerHoldShare = 0.5D;
    @ConfigDoc(value = "Distance in blocks within which the chase, the dash bend and the ramp hold work.", impact = "Higher values follow quarry further off.")
    double followBlocks = 24D;
    @ConfigDoc(value = "Distance in blocks past which the mark is dropped.", impact = "Higher values keep a mark on distant quarry.")
    double dropBlocks = 64D;
    @ConfigDoc(value = "Widest angle in degrees between your sprint and the quarry that counts as chasing it.", impact = "Higher values accept looser chases.")
    double chaseDegrees = 45D;
    @ConfigDoc(value = "Milliseconds each follow step holds top speed.", impact = "Higher values carry top speed through brief turns.")
    long chaseHoldMillis = 400L;
    @ConfigDoc(value = "Milliseconds each follow step holds the damage ramp.", impact = "Higher values leave the ramp held longer after you leave range.")
    long holdPulseMillis = 400L;
    @ConfigDoc(value = "Ticks a bent dash keeps turning.", impact = "Higher values track a moving quarry longer.")
    int homingTicks = 10;
    @ConfigDoc(value = "Most a dash turns toward a creature quarry each tick, in radians.", impact = "Higher values curve harder.")
    double turnRadiansPerTick = 0.35D;
    @ConfigDoc(value = "Distance in blocks from a creature quarry at which the bend ends, within melee reach.", impact = "Higher values end the dash farther out.")
    double meleeReach = 2.5D;
    @ConfigDoc(value = "Ticks after a dash in which a hit on the quarry gives the charge back.", impact = "Higher values forgive a later swing.")
    long refundWindowTicks = 30L;
  }
}
