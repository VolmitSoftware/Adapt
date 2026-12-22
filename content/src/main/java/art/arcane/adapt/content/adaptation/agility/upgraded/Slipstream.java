package art.arcane.adapt.content.adaptation.agility.upgraded;

import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import java.util.Map;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.LingeringSound;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.agility.AgilityMarathoner;
import art.arcane.adapt.content.adaptation.agility.AgilityRecharge;
import art.arcane.adapt.content.adaptation.agility.AgilityRunRamp;
import art.arcane.adapt.content.adaptation.agility.AgilitySlide;
import art.arcane.adapt.content.adaptation.agility.AgilitySlipstreamSlide;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Wind Up, Slipstream Slide and Marathoner fused: running keeps adding speed up to a ceiling that rises with level, a
 * sprint-sneak slide carries the run through instead of ending it, and sprinting drains no hunger. Featherfoot runs at
 * {@link #featherfootLevel} for the holder; Vault is kept at its only level by every Agility mutation.
 */
public class Slipstream extends SkillUpgrade<Slipstream.Config> {
  public static final Id ID = Id.adapt("agility/upgrade/slipstream");

  public final AgilityRunRamp runRamp = new AgilityRunRamp(this, playerState(),
      (PlayerRef player, double ticks) -> addStat(player, "agility.slipstream.full-speed-ticks", ticks));
  public final AgilitySlide slide = new AgilitySlide(this);
  private final Cooldowns slideCooldown = cooldowns();
  private final Cooldowns lastSprint = cooldowns();
  private final Cooldowns slideCarry = cooldowns();
  private final MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_SLIDE);
  private static final List<Consumer<PlayerRef>> SLIDE_WATCHERS = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<PlayerRef, Double>> RESET_WATCHERS = new CopyOnWriteArrayList<>();
  private static final List<Predicate<PlayerTeleportEvent>> KEPT_TELEPORTS = new CopyOnWriteArrayList<>();
  /** The combined movement cap every source of run speed stays under. */
  private static final double COMBINED_MOVEMENT_CAP = 1.5D;
  private final Map<UUID, Long> heldUntil = playerState();
  private final Map<UUID, Long> carriedUntil = playerState();
  private final Map<UUID, Long> filledUntil = playerState();
  private final Map<UUID, Double> seeds = playerState();
  private final Map<UUID, Map<Id, Double>> ceilingBonuses = playerState();
  private final Map<UUID, Map<Id, Double>> rampRates = playerState();

  public Slipstream() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("blue_ice"));
    setInterval(50);
    kernel.onAct(ID, this::slid);
    pulseOwners(() -> 1000L, kernel::hasGrants, (UUID id) -> MotionGrant.live(),
        (PlayerRef p) -> kernel.sync(p, ID, new MotionTuning(getActiveLevel(p), Map.of(
            "speed", getSlideForce(getActiveLevel(p)),
            "maxTicks", (double) getSlideTicks(getActiveLevel(p)),
            "cooldown", (double) Math.max(1L, AgilityRecharge.scale(this, p, getSlideCooldownMillis(getActiveLevel(p))) / 50L)))));
  }

  private void slid(PlayerRef p, MotionResult result) {
    if (result.cue() == null || !AgilityMotionIds.CUE_SLIDE.equals(result.cue().id()) || getActiveLevel(p) <= 0) {
      return;
    }
    slideCarry.mark(p.uuid());
    int level = getActiveLevel(p);
    HudStatus.cooldown(p, this, (getSlideTicks(level) * 50L) + getSlideCooldownMillis(level));
    cue(p, MutationCue.BOON);
    addStat(p, "agility.slipstream.slides", 1);
    started(p);
  }

  /**
   * Calls {@code watcher} on the player's thread as each Slipstream slide starts, whichever key or kernel set it off.
   */
  public static Subscription onSlide(Consumer<PlayerRef> watcher) {
    SLIDE_WATCHERS.add(watcher);
    return () -> SLIDE_WATCHERS.remove(watcher);
  }

  private static void started(PlayerRef p) {
    for (Consumer<PlayerRef> watcher : SLIDE_WATCHERS) {
      AdaptApi.scheduler().runEntity(p, () -> watcher.accept(p));
    }
  }

  private boolean kernelSliding(PlayerRef p) {
    return MotionGrant.live() && kernel.state(p).phase() == AgilityKernels.SLIDING;
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, AgilitySlipstreamSlide.CONTROL);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    clear(player.player());
  }

  @Override
  public void unregister() {
    super.unregister();
    slide.shutdown();
    kernel.clear(ID);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getSpeedPerStep(level), 0), 1);
    statLore(v, Format.f(getSlideForce(level) * 20D, 1), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getSlideCooldownMillis(level), 1), 3);
    statLore(v, Format.pc(getMaximumSpeedBonus(level), 0), 4);
    statLore(v, featherfootLevel(level), 5);
  }

  /** Whether the player's run has reached Slipstream's top speed. */
  public boolean atFullSpeed(PlayerRef p) {
    int level = getActiveLevel(p);
    return level > 0 && runRamp.bonus(p.uuid()) >= getMaximumSpeedBonus(level) - 1.0E-6D;
  }

  /** Whether the player is in a Slipstream slide. */
  public boolean sliding(PlayerRef p) {
    return MotionGrant.live() ? kernelSliding(p) : slide.sliding(p.uuid());
  }

  /** The run speed bonus Slipstream gives the player now, as a share of walking speed; 0 when not running. */
  public double bonus(PlayerRef p) {
    return runRamp.bonus(p.uuid());
  }

  /** The run speed share Slipstream gives the player now, from the run ramp; 0 when not running. */
  public double runBonus(PlayerRef p) {
    return runRamp.bonus(p.uuid());
  }

  /** The player's run bonus as a share of Slipstream's top bonus, 0 to 1; 0 without Slipstream. */
  public static double bonusShare(PlayerRef player) {
    Slipstream stream = AdaptApi.content().adaptation(ID).filter(Slipstream.class::isInstance).map(Slipstream.class::cast)
        .orElse(null);
    int level = stream == null ? 0 : stream.getActiveLevel(player);
    if (level <= 0) {
      return 0D;
    }
    double top = stream.getMaximumSpeedBonus(level);
    return top <= 0D ? 0D : Math.max(0D, Math.min(1D, stream.bonus(player) / top));
  }

  /**
   * Keeps the run bonus from resetting when the run stops until {@code untilMillis}; it never raises it, 0 releases,
   * and death, logout, a world change, a mount, a glide or a swim still end it.
   */
  public void holdRun(UUID player, long untilMillis) {
    if (untilMillis <= 0L) {
      heldUntil.remove(player);
    } else {
      heldUntil.put(player, untilMillis);
    }
  }

  /**
   * Keeps the run bonus through a sprint stop for {@code millis} once it has reached the configured minimum; a smaller
   * bonus is left to reset.
   */
  public void hold(PlayerRef p, long millis) {
    if (millis > 0L && runRamp.bonus(p.uuid()) >= getConfig().holdMinimumBonus) {
      holdRun(p.uuid(), System.currentTimeMillis() + millis);
    }
  }

  /** Counts the run as carried for {@code millis}, as a slide does, so a sprint stop inside it keeps building. */
  public void carry(PlayerRef player, long millis) {
    carriedUntil.put(player.uuid(), System.currentTimeMillis() + Math.max(0L, millis));
  }

  /**
   * Raises the run ceiling by {@code share} of walking speed for {@code source}; 0 removes it. The ceiling stays under
   * the combined movement cap.
   */
  public void ceilingBonus(UUID player, Id source, double share) {
    perSource(ceilingBonuses, player, source, share, 0D);
  }

  /** Multiplies how fast the run builds for {@code source}; the highest source wins and 1 removes it. */
  public void rampRate(UUID player, Id source, double multiplier) {
    perSource(rampRates, player, source, multiplier, 1D);
  }

  /** Sets the run to its ceiling and keeps it there for {@code millis} while the player runs. */
  public void fill(UUID player, long millis) {
    filledUntil.put(player, System.currentTimeMillis() + Math.max(0L, millis));
    AgilityRunRamp.State state = runRamp.states.get(player);
    PlayerRef p = AdaptApi.platform().host().player(player);
    int level = p == null ? 0 : getActiveLevel(p);
    if (state != null && level > 0) {
      state.runningTicks = Math.max(state.runningTicks, ticksFor(p, level, ceiling(player, level)));
      state.snapNext = true;
    }
  }

  /** Starts the player's next run at {@code bonus}, held to the live ceiling, instead of from nothing. */
  public void seed(UUID player, double bonus) {
    if (bonus <= 0D) {
      seeds.remove(player);
    } else {
      seeds.put(player, bonus);
    }
  }

  /** Lifts the current run bonus to at least {@code floor}, held to the live ceiling; a higher bonus stays. */
  public void raiseBonus(UUID player, double floor) {
    AgilityRunRamp.State state = runRamp.states.get(player);
    PlayerRef p = AdaptApi.platform().host().player(player);
    int level = p == null ? 0 : getActiveLevel(p);
    if (state == null || level <= 0) {
      return;
    }
    double target = Math.min(floor, ceiling(player, level));
    if (target > runRamp.bonus(player)) {
      state.runningTicks = Math.max(state.runningTicks, ticksFor(p, level, target));
      state.snapNext = true;
    }
  }

  /** Adds {@code steps} steps to the current run toward the ceiling. */
  public void bump(PlayerRef player, int steps) {
    AgilityRunRamp.State state = runRamp.states.get(player.uuid());
    int level = getActiveLevel(player);
    if (state != null && level > 0 && steps > 0) {
      state.runningTicks += steps * ticksPerStep(player.uuid());
    }
  }

  /** Makes the next slide ready at once. */
  public void resetSlide(UUID player) {
    slideCooldown.clear(player);
    PlayerRef p = AdaptApi.platform().host().player(player);
    if (p != null && kernel.granted(player)) {
      kernel.charge(p, kernel.state(p).charges(), 0);
    }
    HudStatus.clear(player, this, HudGlyph.COOLDOWN);
  }

  /** Teleports {@code keep} accepts, such as rift arrivals, do not stop the slide or the run. */
  public static Subscription keepOnRiftTeleport(Predicate<PlayerTeleportEvent> keep) {
    KEPT_TELEPORTS.add(keep);
    return () -> KEPT_TELEPORTS.remove(keep);
  }

  /** Reports the bonus a run had as it ends for any reason, before it is cleared. */
  public static Subscription onReset(BiConsumer<PlayerRef, Double> watcher) {
    RESET_WATCHERS.add(watcher);
    return () -> RESET_WATCHERS.remove(watcher);
  }

  private static void perSource(Map<UUID, Map<Id, Double>> values, UUID player, Id source, double value, double none) {
    if (Math.abs(value - none) < 1.0E-9D) {
      Map<Id, Double> held = values.get(player);
      if (held != null) {
        held.remove(source);
        if (held.isEmpty()) {
          values.remove(player);
        }
      }
      return;
    }
    values.computeIfAbsent(player, (UUID ignored) -> new ConcurrentHashMap<>()).put(source, value);
  }

  /** The player's run ceiling now: the level's top bonus plus every ceiling source, under the combined cap. */
  private double ceiling(UUID player, int level) {
    double ceiling = getMaximumSpeedBonus(level);
    Map<Id, Double> extra = ceilingBonuses.get(player);
    if (extra != null) {
      for (double share : extra.values()) {
        ceiling += share;
      }
    }
    return Math.max(0D, Math.min(COMBINED_MOVEMENT_CAP, ceiling));
  }

  private double ticksPerStep(UUID player) {
    double rate = 1D;
    Map<Id, Double> rates = rampRates.get(player);
    if (rates != null) {
      for (double multiplier : rates.values()) {
        rate = Math.max(rate, multiplier);
      }
    }
    return getConfig().ticksPerStep / Math.max(1.0E-3D, rate);
  }

  private double ticksFor(PlayerRef p, int level, double bonus) {
    double perStep = getSpeedPerStep(level);
    return perStep <= 0D ? 0D : (bonus / perStep) * ticksPerStep(p.uuid());
  }

  private static boolean before(Map<UUID, Long> until, UUID id) {
    Long end = until.isEmpty() ? null : until.get(id);
    if (end == null) {
      return false;
    }
    if (System.currentTimeMillis() < end) {
      return true;
    }
    until.remove(id, end);
    return false;
  }

  public int featherfootLevel(int level) {
    return level <= 0 ? 0 : getConfig().featherfootLevelBase + level;
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    UUID id = p.uuid();
    if (p.isSprinting()) {
      lastSprint.mark(id);
    }

    if (!p.isSprinting() && !runRamp.tracking(id)) {
      return;
    }

    int level = getActiveLevel(p);
    boolean running = p.isSprinting() || carried(id, level);
    boolean eligible = level > 0 && AgilityRunRamp.eligible(p, true);
    if (!running && eligible && before(heldUntil, id)) {
      return;
    }
    if (!running || !eligible) {
      reset(p);
      return;
    }

    if (!runRamp.tracking(id)) {
      startRun(p, level);
    }
    if (before(filledUntil, id)) {
      AgilityRunRamp.State state = runRamp.states.get(id);
      state.runningTicks = Math.max(state.runningTicks, ticksFor(p, level, ceiling(id, level)));
      state.snapNext = true;
    }
    runRamp.update(p, ramp(p, level), System.currentTimeMillis());
  }

  private void startRun(PlayerRef p, int level) {
    Double seed = seeds.remove(p.uuid());
    if (seed == null && !before(filledUntil, p.uuid())) {
      return;
    }
    AgilityRunRamp.State state = runRamp.states.computeIfAbsent(p.uuid(), (UUID ignored) -> new AgilityRunRamp.State());
    if (seed != null) {
      state.runningTicks = ticksFor(p, level, Math.min(seed, ceiling(p.uuid(), level)));
      state.snapNext = true;
    }
  }

  private void reset(PlayerRef p) {
    double bonus = runRamp.bonus(p.uuid());
    if (bonus > 0D && !RESET_WATCHERS.isEmpty()) {
      for (BiConsumer<PlayerRef, Double> watcher : RESET_WATCHERS) {
        watcher.accept(p, bonus);
      }
    }
    runRamp.clear(p);
  }

  @Handle
  public void on(PlayerToggleSprintEvent e) {
    PlayerRef p = e.player();
    if (!e.isSprinting() && !carried(p.uuid(), getActiveLevel(p)) && !before(heldUntil, p.uuid())) {
      reset(p);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    if (MotionGrant.live()) {
      return;
    }
    PlayerRef p = e.player();
    if (!e.isSneaking()) {
      if (preference(p, AgilitySlipstreamSlide.CONTROL) == AgilitySlipstreamSlide.Control.HOLD) {
        slide.stop(p);
      }
      return;
    }

    withAdaptedPlayer(p, e, () -> attemptSlide(p));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExhaustionEvent e) {
    PlayerRef p = e.player();
    if (e.exhaustion() <= 0F || !AgilityMarathoner.isSprintExhaustion(e.reason(), p.isSprinting())
        || getActiveLevel(p) <= 0) {
      return;
    }

    addStat(p, "agility.slipstream.hunger-saved", e.exhaustion());
    e.setExhaustion(0F);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    clear(e.player());
  }

  @Handle
  public void on(PlayerDeathEvent e) {
    clear(e.player());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerTeleportEvent e) {
    for (Predicate<PlayerTeleportEvent> keep : KEPT_TELEPORTS) {
      if (keep.test(e)) {
        return;
      }
    }
    slide.stop(e.player());
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    forgetHolds(e.player().uuid());
  }

  private void attemptSlide(PlayerRef p) {
    UUID id = p.uuid();
    if (!slide.accepting() || !AgilitySlide.eligible(p, lastSprint.remaining(id, 350L) > 0)) {
      return;
    }

    int level = getActiveLevel(p);
    long cooldownMillis = AgilityRecharge.scale(this, p, getSlideCooldownMillis(level));
    if (level <= 0 || !slideCooldown.isReady(id, cooldownMillis)) {
      return;
    }

    Vec3 direction = p.location().direction().withY(0);
    if (direction.lengthSquared() <= 1.0E-4D) {
      return;
    }

    slideCooldown.mark(id, cooldownMillis);
    int slideTicks = getSlideTicks(level);
    slideCarry.mark(id);
    slide.launch(p, direction.normalize(), getSlideForce(level), slideTicks,
        getConfig().slideFrictionReduction);
    cue(p, MutationCue.BOON);
    LingeringSound lingering = linger(p);
    AdaptApi.scheduler().runEntity(p, lingering::stop, slideTicks);
    addStat(p, "agility.slipstream.slides", 1);
    started(p);
  }

  private boolean carried(UUID id, int level) {
    return slide.sliding(id) || slideCarry.remaining(id, (getSlideTicks(level) * 50L) + getConfig().carryGraceMillis) > 0
        || before(carriedUntil, id);
  }

  private void clear(PlayerRef p) {
    reset(p);
    slide.stop(p);
    forgetHolds(p.uuid());
  }

  private void forgetHolds(UUID id) {
    heldUntil.remove(id);
    carriedUntil.remove(id);
    filledUntil.remove(id);
    seeds.remove(id);
  }

  public AgilityRunRamp.Ramp ramp(int level) {
    double speedPerStep = getSpeedPerStep(level);
    return new AgilityRunRamp.Ramp(getConfig().ticksPerStep, false,
        (double progress) -> Math.min(getMaximumSpeedBonus(level), progress * speedPerStep), getConfig().speedLerpPerTick, getConfig().movementVelocityThreshold);
  }

  private AgilityRunRamp.Ramp ramp(PlayerRef p, int level) {
    if (ceilingBonuses.isEmpty() && rampRates.isEmpty()) {
      return ramp(level);
    }
    double speedPerStep = getSpeedPerStep(level);
    double ceiling = ceiling(p.uuid(), level);
    return new AgilityRunRamp.Ramp(ticksPerStep(p.uuid()), false,
        (double progress) -> Math.min(ceiling, progress * speedPerStep), getConfig().speedLerpPerTick, getConfig().movementVelocityThreshold);
  }

  public double getMaximumSpeedBonus(int level) {
    return getConfig().maximumSpeedBonusBase + (level * getConfig().maximumSpeedBonusPerLevel);
  }

  double getSpeedPerStep(int level) {
    return getConfig().speedPerStepBase + (level * getConfig().speedPerStepPerLevel);
  }

  public double getSlideForce(int level) {
    return getConfig().slideForceBase + (level * getConfig().slideForcePerLevel);
  }

  public long getSlideCooldownMillis(int level) {
    return (long) Math.max(getConfig().minimumSlideCooldownMillis,
        getConfig().slideCooldownMillisBase - (level * getConfig().slideCooldownMillisPerLevel));
  }

  public int getSlideTicks(int level) {
    return Math.max(3, getConfig().slideTicksBase + (level * getConfig().slideTicksPerLevel));
  }

  @ConfigDescription("Running keeps adding speed up to a ceiling, slides carry the run, sprinting drains no hunger, and Featherfoot comes along.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Running ticks that make up one step of the speed ramp.", impact = "Lower values make speed climb faster.")
    double ticksPerStep = 100;
    @ConfigDoc(value = "Relative movement speed gained per step before level scaling.", impact = "Higher values make every step of running faster.")
    double speedPerStepBase = 0.10;
    @ConfigDoc(value = "Relative movement speed per step added per level.", impact = "Higher values reward higher levels more.")
    double speedPerStepPerLevel = 0.05;
    @ConfigDoc(value = "Share of the gap to the target speed closed each tick.", impact = "Higher values make the speed follow the ramp more tightly.")
    double speedLerpPerTick = 0.45;
    @ConfigDoc(value = "Horizontal speed in blocks per tick needed to count as running at full speed.", impact = "Higher values need clearer movement before the full-speed trail and stat.")
    double movementVelocityThreshold = 0.015;
    @ConfigDoc(value = "Slide velocity in blocks per tick before level scaling.", impact = "Higher values throw the slide further.")
    double slideForceBase = 0.6;
    @ConfigDoc(value = "Slide velocity in blocks per tick added per level.", impact = "Higher values reward higher levels more.")
    double slideForcePerLevel = 0.15;
    @ConfigDoc(value = "Prone ticks of a slide before level scaling.", impact = "Higher values keep the slide going longer.")
    int slideTicksBase = 14;
    @ConfigDoc(value = "Prone ticks added per level.", impact = "Higher values lengthen slides at higher levels.")
    int slideTicksPerLevel = 4;
    @ConfigDoc(value = "Fraction of ground friction removed during a slide.", impact = "Higher values keep more momentum while prone.")
    double slideFrictionReduction = 0.9;
    @ConfigDoc(value = "Slide cooldown before level scaling, in milliseconds.", impact = "Higher values make slides rarer.")
    double slideCooldownMillisBase = 3000;
    @ConfigDoc(value = "Slide cooldown removed per level, in milliseconds.", impact = "Higher values make higher levels slide more often.")
    double slideCooldownMillisPerLevel = 600;
    @ConfigDoc(value = "Shortest slide cooldown at any level, in milliseconds.", impact = "Lower values allow slides back to back.")
    double minimumSlideCooldownMillis = 900;
    @ConfigDoc(value = "Time after a slide ends during which the run still counts without sprinting, in milliseconds.", impact = "Higher values give more time to start sprinting again after a slide.")
    long carryGraceMillis = 750;
    @ConfigDoc(value = "Highest relative movement speed a run can reach before level scaling.", impact = "Higher values let long runs go faster; very high values outrun chunk loading and anti-cheat.")
    double maximumSpeedBonusBase = 0.4;
    @ConfigDoc(value = "Highest relative movement speed added per level.", impact = "Higher values reward higher levels more.")
    double maximumSpeedBonusPerLevel = 0.2;
    @ConfigDoc(value = "Smallest run bonus, as a share of walking speed, that a hold keeps through a sprint stop.", impact = "Higher values stop short runs from being held.")
    double holdMinimumBonus = 0.2;
    @ConfigDoc(value = "Featherfoot level at upgrade level 0; each upgrade level adds one.", impact = "Higher values unlock more Featherfoot surfaces sooner.")
    int featherfootLevelBase = 1;
  }
}
