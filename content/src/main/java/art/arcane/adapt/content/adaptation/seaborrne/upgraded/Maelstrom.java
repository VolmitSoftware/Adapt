package art.arcane.adapt.content.adaptation.seaborrne.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.seaborrne.PredictedMotion;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneCharges;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneJet;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneSurge;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTridentMastery;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTridents;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/**
 * Tidecaller, Hydro Jet, Trident Mastery and Storm Strike fused: a trident swing in water surges and a sneak while
 * swimming jets, both from one charge pool; tridents hit harder and turn back the moment they strike, and the lent
 * Storm Strike calls lightning on its own events. A swing with anything else, or
 * at a block within reach, does not surge.
 */
public class Maelstrom extends SkillUpgrade<Maelstrom.Config> {
  public static final Id ID = Id.adapt("seaborne/upgrade/maelstrom");

  private static final double MINING_REACH = 4.5D;
  /** Per-tick speed kept in air, the loosest drag a surge meets; sizing against it never overshoots. */
  private static final double AIR_DRAG = 0.91D;
  private static final int SURGE_HIT_TICKS = 10;
  private static final double SURGE_HIT_REACH = 1.2D;
  private static final List<BiConsumer<PlayerRef, Vec3>> SURGE_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<PlayerRef, LivingRef>> SURGE_HIT_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<BiFunction<PlayerRef, Vec3, Vec3>> STEERS = new CopyOnWriteArrayList<>();
  private static final List<ReturnListener> RETURN_LISTENERS = new CopyOnWriteArrayList<>();
  private static final DataKey<Integer> LEVEL_KEY = DataKey.adapt("upgraded_seaborne_maelstrom_level", DataCodecs.INT);
  private final SeaborneCharges charges = new SeaborneCharges(this, playerState(), () -> getConfig().chargeRegenMillis);
  private final SeaborneTridents tridents = new SeaborneTridents(this, LEVEL_KEY, new SeaborneTridents.Recall() {
    @Override
    public boolean enabled(PlayerRef thrower) {
      return true;
    }

    @Override
    public double speed(int level) {
      return getRecallSpeed(level);
    }

    @Override
    public int graceTicks(int level) {
      return getConfig().flightTicks;
    }

    @Override
    public void returning(PlayerRef thrower, Loc tridentLocation) {
      cue(tridentLocation, new FxCue(SeaborneDeclarations.Cues.TRIDENT_WAKE, FxArgs.builder().flag("vortex", true).build()), FxPriority.TRAIL, FxKind.AESTHETIC, thrower, (FxEmitter fallback) -> fallback.particle(Particles.BUBBLE, 3, 0D, 0D, 0D, 0.1D, 0.02D));
    }

    @Override
    public void turned(PlayerRef thrower, ProjectileRef trident) {
      returned(thrower, trident, null, trident.location());
    }
  });

  private Subscription accepted = Subscription.NONE;

  public Maelstrom() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("trident"));
  }

  /** Whether Maelstrom's pool drives the player's predicted jet, in place of Hydro Jet's. */
  public static boolean owns(PlayerRef player) {
    Maelstrom maelstrom = instance();
    return maelstrom != null && maelstrom.isEnabled() && maelstrom.getActiveLevel(player) > 0;
  }

  /** The registered Maelstrom, or null. */
  public static @Nullable Maelstrom instance() {
    return AdaptApi.content().adaptation(ID).filter(Maelstrom.class::isInstance).map(Maelstrom.class::cast).orElse(null);
  }

  /** Whole charges ready in the player's Maelstrom pool; 0 without Maelstrom. */
  public int charges(PlayerRef player) {
    int level = getActiveLevel(player);
    return level <= 0 ? 0 : charges.available(player, getMaxCharges(level));
  }

  /** Spends one charge from the player's Maelstrom pool and resyncs a predicted client; false when none is ready. */
  public boolean spendCharge(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !charges.spend(player, getMaxCharges(level))) {
      return false;
    }
    if (PredictedMotion.available()) {
      PredictedMotion.charges(player, SeaborneDeclarations.Kernels.HYDRO_JET, charges.available(player, getMaxCharges(level)));
    }
    return true;
  }

  /** Gives back up to {@code count} charges to the player's Maelstrom pool, capped at its maximum; the number given. */
  public int refundCharges(PlayerRef player, int count) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return 0;
    }
    int given = charges.refund(player, count, getMaxCharges(level));
    if (given > 0 && PredictedMotion.available()) {
      PredictedMotion.charges(player, SeaborneDeclarations.Kernels.HYDRO_JET, charges.available(player, getMaxCharges(level)));
    }
    return given;
  }

  /**
   * A Maelstrom surge along {@code direction}, wet or dry, at Maelstrom's surge strength for the player's working level
   * and sized to carry them at most {@code maxBlocks}; spends no charge. False without Maelstrom, with no direction, or
   * with a wall ahead.
   */
  public static boolean surgeToward(PlayerRef player, Vec3 direction, double maxBlocks) {
    Maelstrom maelstrom = instance();
    if (maelstrom == null || maxBlocks <= 0D) {
      return false;
    }
    int level = Mutations.workingLevel(maelstrom, player);
    if (level <= 0) {
      return false;
    }
    Vec3 heading = steer(player, direction);
    if (heading.lengthSquared() <= 0.000001D
        || SeaborneSurge.blockedAhead(player, heading.normalize(), maelstrom.getConfig().wallCheckDistance)) {
      return false;
    }
    double strength = Math.min(maelstrom.getSurgeStrength(level), maxBlocks * (1D - AIR_DRAG));
    double max = Math.max(0D, maelstrom.getConfig().maxSurgeVelocity);
    Vec3 velocity = heading.normalize().multiply(Math.max(0D, Math.min(strength, max)));
    player.setVelocity(velocity);
    maelstrom.surged(player, heading.normalize());
    return true;
  }

  /** {@link #surgeToward} at {@code target}, stopping {@code stopShort} blocks before it. */
  public boolean surgeTo(PlayerRef player, Loc target, double stopShort) {
    if (!target.sameWorld(player.location())) {
      return false;
    }
    Vec3 toTarget = target.position().subtract(player.location().position());
    double distance = toTarget.length() - Math.max(0D, stopShort);
    return distance > 0D && surgeToward(player, toTarget, distance);
  }

  /** Calls {@code listener} with the heading of every Maelstrom surge and jet. */
  public static Subscription onSurge(BiConsumer<PlayerRef, Vec3> listener) {
    SURGE_LISTENERS.add(listener);
    return () -> SURGE_LISTENERS.remove(listener);
  }

  /** Calls {@code hit} once for each creature the player passes through during a surge. */
  public static Subscription onSurgeHit(BiConsumer<PlayerRef, LivingRef> hit) {
    SURGE_HIT_LISTENERS.add(hit);
    return () -> SURGE_HIT_LISTENERS.remove(hit);
  }

  /** Lets {@code steer} replace a surge's heading as it starts, which also tells it the surge started. */
  public static Subscription surgeDirection(BiFunction<PlayerRef, Vec3, Vec3> steer) {
    STEERS.add(steer);
    return () -> STEERS.remove(steer);
  }

  /** Calls {@code listener} each time Maelstrom turns a thrown trident back. */
  public static Subscription onReturn(ReturnListener listener) {
    RETURN_LISTENERS.add(listener);
    return () -> RETURN_LISTENERS.remove(listener);
  }

  /** Maelstrom's trident return speed for the player, else the kept Trident Mastery's; 0 with neither. */
  public static double recallSpeed(PlayerRef player) {
    Maelstrom maelstrom = instance();
    int level = maelstrom == null ? 0 : maelstrom.getActiveLevel(player);
    return level > 0 ? maelstrom.getRecallSpeed(level) : SeaborneTridents.masteryRecallSpeed(mastery(), player);
  }

  /** Maelstrom's trident damage bonus fraction for the player, else the kept Trident Mastery's; 0 with neither. */
  public static double tridentBonus(PlayerRef player) {
    Maelstrom maelstrom = instance();
    int level = maelstrom == null ? 0 : maelstrom.getActiveLevel(player);
    return level > 0 ? maelstrom.getTridentBonus(level) : SeaborneTridents.masteryBonus(mastery(), player);
  }

  private static @Nullable SeaborneTridentMastery mastery() {
    return AdaptApi.content().adaptation(SeaborneTridentMastery.ID).filter(SeaborneTridentMastery.class::isInstance)
        .map(SeaborneTridentMastery.class::cast).orElse(null);
  }

  /**
   * Maelstrom's while-wet lightning, the lent Storm Strike, for a hit by a projectile {@code thrower} owns. False when
   * the thrower lacks Maelstrom or is not wet, or no bolt landed.
   */
  public boolean answerHit(PlayerRef thrower, LivingRef target, Loc at) {
    if (getActiveLevel(thrower) <= 0 || !SeaborneWet.isWet(thrower) || !target.location().sameWorld(at)) {
      return false;
    }
    SeaborneStormStrike storm = AdaptApi.content().adaptation(SeaborneStormStrike.ID)
        .filter(SeaborneStormStrike.class::isInstance).map(SeaborneStormStrike.class::cast).orElse(null);
    return storm != null && storm.strikeAt(thrower, target);
  }

  /** Turns {@code trident} back to {@code thrower} through Maelstrom's return; false without Maelstrom or when not theirs. */
  public boolean recall(PlayerRef thrower, ProjectileRef trident) {
    int level = getActiveLevel(thrower);
    if (!tridents.recallNow(trident, thrower, level)) {
      return false;
    }
    if (SeaborneTridents.markTurned(trident)) {
      returned(thrower, trident, null, trident.location());
    }
    return true;
  }

  /** {@link #recall} for the trident's own thrower. */
  public static boolean recallNow(ProjectileRef trident) {
    Maelstrom maelstrom = instance();
    return maelstrom != null && trident.shooter() instanceof PlayerRef thrower && maelstrom.recall(thrower, trident);
  }

  private static Vec3 steer(PlayerRef player, Vec3 direction) {
    Vec3 heading = direction;
    for (BiFunction<PlayerRef, Vec3, Vec3> steer : STEERS) {
      Vec3 steered = steer.apply(player, heading);
      if (steered != null) {
        heading = steered;
      }
    }
    return heading;
  }

  private void returned(PlayerRef thrower, ProjectileRef trident, @Nullable LivingRef struck, Loc at) {
    for (ReturnListener listener : RETURN_LISTENERS) {
      listener.returned(thrower, trident, struck, at);
    }
  }

  /** Tells surge listeners and follows the player for creatures the surge carries them through. */
  private void surged(PlayerRef player, Vec3 heading) {
    for (BiConsumer<PlayerRef, Vec3> listener : SURGE_LISTENERS) {
      listener.accept(player, heading);
    }
    SeaborneSurge.surged(player);
    if (!SURGE_HIT_LISTENERS.isEmpty()) {
      followHits(player, new HashSet<>(), 1);
    }
  }

  private void followHits(PlayerRef player, Set<UUID> struck, int tick) {
    if (tick > SURGE_HIT_TICKS) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isOnline() || player.isDead()) {
        return;
      }
      Vec3 at = player.location().position();
      for (EntityRef entity : player.world().entitiesIn(Box.around(at, SURGE_HIT_REACH, SURGE_HIT_REACH, SURGE_HIT_REACH),
          (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.uuid().equals(player.uuid()) && !candidate.isDead())) {
        if (struck.add(entity.uuid())) {
          for (BiConsumer<PlayerRef, LivingRef> listener : SURGE_HIT_LISTENERS) {
            listener.accept(player, (LivingRef) entity);
          }
        }
      }
      followHits(player, struck, tick + 1);
    }, 1);
  }

  @Override
  protected void onRuntimeActivated() {
    if (PredictedMotion.available()) {
      accepted = MotionLedger.port().onAct(SeaborneDeclarations.Kernels.HYDRO_JET, this::accepted);
    }
  }

  @Override
  public void unregister() {
    accepted.cancel();
    accepted = Subscription.NONE;
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!PredictedMotion.available() || !owns(player)) {
      return;
    }
    int level = getActiveLevel(player);
    PredictedMotion.sync(player, SeaborneDeclarations.Kernels.HYDRO_JET,
        new MotionTuning(level, Map.of("speed", getJetForce(level), "lava", SeaborneHydroJet.lavaShare(player))));
    boolean fed = SeaborneJet.respectsFoodReserve(player.foodLevel(), player.saturation(), player.exhaustion(),
        getConfig().hungerCost, 0);
    PredictedMotion.charges(player, SeaborneDeclarations.Kernels.HYDRO_JET,
        fed ? charges.available(player, getMaxCharges(level)) : 0);
  }

  private void accepted(PlayerRef player, MotionResult result) {
    if (result.chargeSpend() <= 0 || result.velocity() == null || !owns(player)) {
      return;
    }
    withPlayerThread(player, () -> {
      int level = getActiveLevel(player);
      if (level <= 0 || !charges.spend(player, getMaxCharges(level))) {
        return;
      }
      player.setExhaustion(player.exhaustion() + (float) getConfig().hungerCost);
      PredictedMotion.charges(player, SeaborneDeclarations.Kernels.HYDRO_JET,
          charges.available(player, getMaxCharges(level)));
      addStat(player, "seaborne.maelstrom.jets", 1);
      cue(player, MutationCue.BOON);
      SeaborneHydroJet.jetted(player, result.velocity().normalize());
      for (BiConsumer<PlayerRef, Vec3> listener : SURGE_LISTENERS) {
        listener.accept(player, result.velocity().normalize());
      }
    });
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getMaxCharges(level), 1);
    statLore(v, Format.pc(getTridentBonus(level), 0), 2);
    statLore(v, Format.f(getRecallSpeed(level), 1), 3);
    grantedLore(v, level);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (PredictedMotion.available() || !e.isSneaking() || !player.isSwimming()) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    if (!SeaborneJet.respectsFoodReserve(player.foodLevel(), player.saturation(), player.exhaustion(), getConfig().hungerCost, 0)
        || !charges.spend(player, getMaxCharges(level))) {
      FxPresets.failFizzle(this, player);
      return;
    }

    Vec3 direction = SeaborneJet.launch(player, getJetForce(level), getConfig().hungerCost);
    fx(player.location().add(0D, 0.5D, 0D), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .trail(Particles.BUBBLE, -direction.x(), -direction.y(), -direction.z(), 1.6D, 12);
    addStat(player, "seaborne.maelstrom.jets", 1);
    SeaborneHydroJet.launched(player, direction);
    cue(player, MutationCue.BOON);
    for (BiConsumer<PlayerRef, Vec3> listener : SURGE_LISTENERS) {
      listener.accept(player, direction);
    }
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(PlayerAnimationEvent e) {
    if (e.animation() != PlayerAnimationEvent.Animation.ARM_SWING) {
      return;
    }
    surge(e.player());
  }

  void surge(PlayerRef player) {
    if (!SeaborneTridents.TRIDENT.equals(player.inventory().mainHand().type()) || !SeaborneSurge.inWater(player)
        || player.targetBlock(MINING_REACH) != null) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    Vec3 steered = steer(player, SeaborneSurge.direction(player, false));
    Vec3 direction = steered.lengthSquared() > 0.000001 ? steered.normalize() : Vec3.ZERO;
    if (direction.lengthSquared() <= 0.000001 || SeaborneSurge.blockedAhead(player, direction, getConfig().wallCheckDistance)
        || !charges.spend(player, getMaxCharges(level))) {
      FxPresets.failFizzle(this, player);
      return;
    }

    boolean wasSwimming = player.isSwimming();
    player.setVelocity(SeaborneSurge.velocity(player.velocity(), direction, getSurgeStrength(level), getConfig().surgeLift,
        true, getConfig().maxSurgeVelocity));
    if (wasSwimming) {
      SeaborneSurge.keepSwimming(player);
    }
    cue(player.location().add(0D, 1.0D, 0D), new FxCue(SeaborneDeclarations.Cues.MAELSTROM_SURGE, FxArgs.builder().vector("direction", direction).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .trail(Particles.SPLASH, direction.x(), direction.y(), direction.z(), 2.0D, 14));
    addStat(player, "seaborne.maelstrom.surges", 1);
    cue(player, MutationCue.BOON);
    surged(player, direction);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof ProjectileRef thrown && RangedProjectiles.isCopy(thrown)) {
      return;
    }
    SeaborneTridents.Hit hit = tridents.resolveHit(e);
    if (hit == null) {
      return;
    }

    SeaborneTridents.strike(e, getTridentBonus(hit.level()));
    cue(e.entity().location().add(0D, 1.0D, 0D), new FxCue(SeaborneDeclarations.Cues.TRIDENT_STRIKE, FxArgs.builder().vector("direction", e.entity().location().position().subtract(hit.attacker().location().position())).flag("vortex", true).build()), FxPriority.COMBAT, FxKind.AESTHETIC, hit.attacker(), (FxEmitter fallback) -> fallback.particle(Particles.CRIT, 10, 0D, 0D, 0D, 0.4D, 0.1D));
    if (hit.trident() != null) {
      SeaborneTridents.release(hit.trident());
      if (SeaborneTridents.markTurned(hit.trident())) {
        returned(hit.attacker(), hit.trident(), e.entity() instanceof LivingRef struck ? struck : null, hit.trident().location());
      }
    }
    xpOn(hit.attacker(), e.entity(), getConfig().xpPerTridentHit);
    cue(hit.attacker(), MutationCue.FIGHT);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef trident = e.projectile();
    if (!SeaborneTridents.TRIDENT.equals(trident.type()) || !(trident.shooter() instanceof PlayerRef player)
        || RangedProjectiles.isCopy(trident)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level > 0) {
      tridents.launch(trident, player, level, Math.max(1, getConfig().recallDelayTicks));
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileHitEvent e) {
    SeaborneTridents.recordHit(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    charges.forget(e.player().uuid());
    PredictedMotion.forget(e.player().uuid());
    SeaborneTridents.forget(e.player().uuid());
  }

  int getMaxCharges(int level) {
    return SeaborneCharges.maxCharges(getConfig().chargesBase, getConfig().chargesFactor, getLevelPercent(level));
  }

  double getJetForce(int level) {
    return getConfig().jetForceBase + (level * getConfig().jetForcePerLevel);
  }

  double getSurgeStrength(int level) {
    return getConfig().surgeStrengthBase + (level * getConfig().surgeStrengthPerLevel);
  }

  double getTridentBonus(int level) {
    return SeaborneTridents.damageBonus(getConfig().tridentBonusBase, getConfig().tridentBonusFactor, getLevelPercent(level));
  }

  double getRecallSpeed(int level) {
    return SeaborneTridents.recallSpeed(getConfig().recallSpeedBase, getConfig().recallSpeedFactor, getLevelPercent(level));
  }

  /** A trident Maelstrom turned back: {@code struck} is the creature whose hit turned it, null for a miss. */
  @FunctionalInterface
  public interface ReturnListener {
    void returned(PlayerRef thrower, ProjectileRef trident, @Nullable LivingRef struck, Loc at);
  }

  @ConfigDescription("Surge and jet from one charge pool; tridents hit harder, return the moment they strike, and call storms through the lent Storm Strike.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Charges shared by surge and jet at level 1.", impact = "Higher values allow longer chains of rushes.")
    int chargesBase = 3;
    @ConfigDoc(value = "Charges added between level 1 and the top level.", impact = "Higher values reward higher levels with more rushes.")
    double chargesFactor = 3;
    @ConfigDoc(value = "Time to regain one charge, in milliseconds.", impact = "Lower values refill the pool faster.")
    long chargeRegenMillis = 2000;
    @ConfigDoc(value = "Jet force before level scaling.", impact = "Higher values push each jet farther.")
    double jetForceBase = 1.0;
    @ConfigDoc(value = "Jet force added per level.", impact = "Higher values widen the gap between levels.")
    double jetForcePerLevel = 0.3;
    @ConfigDoc(value = "Hunger exhaustion each jet costs.", impact = "Higher values make jetting more tiring.")
    double hungerCost = 1.5;
    @ConfigDoc(value = "Surge strength before level scaling.", impact = "Higher values make each surge faster.")
    double surgeStrengthBase = 1.1;
    @ConfigDoc(value = "Surge strength added per level.", impact = "Higher values widen the gap between levels.")
    double surgeStrengthPerLevel = 0.3;
    @ConfigDoc(value = "Upward push added to each surge.", impact = "Higher values lift surges toward the surface.")
    double surgeLift = 0.04;
    @ConfigDoc(value = "Fastest speed a surge can leave you with.", impact = "Lower values are gentler on collisions.")
    double maxSurgeVelocity = 2.4;
    @ConfigDoc(value = "Distance ahead checked for walls before a surge, in blocks.", impact = "Higher values refuse surges near walls sooner.")
    double wallCheckDistance = 1.2;
    @ConfigDoc(value = "Trident bonus damage at level 1, as a fraction.", impact = "Higher values raise every trident hit.")
    double tridentBonusBase = 0.3;
    @ConfigDoc(value = "Trident bonus damage added between level 1 and the top level.", impact = "Higher values reward higher levels more.")
    double tridentBonusFactor = 0.4;
    @ConfigDoc(value = "Speed of a returning trident at level 1.", impact = "Higher values bring tridents back faster.")
    double recallSpeedBase = 1.4;
    @ConfigDoc(value = "Return speed added between level 1 and the top level.", impact = "Higher values reward higher levels with faster returns.")
    double recallSpeedFactor = 1.0;
    @ConfigDoc(value = "Ticks a thrown trident flies before turning back when it hits nothing.", impact = "Higher values let missed throws travel farther.")
    int flightTicks = 30;
    @ConfigDoc(value = "Ticks after a throw before the return checks start.", impact = "Higher values delay every return.")
    int recallDelayTicks = 1;
    @ConfigDoc(value = "Skill XP for each trident hit.", impact = "Higher values reward trident fighting.")
    double xpPerTridentHit = 6;
  }
}
