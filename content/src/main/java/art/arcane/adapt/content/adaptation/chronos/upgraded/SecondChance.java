package art.arcane.adapt.content.adaptation.chronos.upgraded;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.DeathSave;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.LingeringSound;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.PressChain;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.adaptation.chronos.ChronosBottle;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosDebt;
import art.arcane.adapt.content.adaptation.chronos.ChronosGesture;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglass;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.chronos.ChronosInstantRecall;
import art.arcane.adapt.content.adaptation.chronos.ChronosRecallHistory;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewindJump;
import art.arcane.adapt.content.adaptation.chronos.ChronosSoundFX;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMassShift;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.motion.RideTracker;
import art.arcane.adapt.content.skill.ChronosDeclarations;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityMountEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import org.jetbrains.annotations.Nullable;

import java.util.Deque;
import java.util.List;
import java.util.UUID;

/**
 * Rewind, Instant Recall and Hourglass Guard fused: one charged rewind to where you stood seconds ago, with your health
 * and hunger from then. Sneak and swap hands to spend it, or a killing blow spends it for you, with the hourglass save
 * on top; the save leaves the health you had before the blow, at most half. Part of every hit is owed later, as
 * Borrowed Time owes it, and any rewind clears what is still owed.
 */
public class SecondChance extends SkillUpgrade<SecondChance.Config> implements DeathSave {
  /** Abilities that answer a triggered rewind in place of the history rewind, such as a Hunted Mark recall. */
  public static final PressChain REWINDS = new PressChain();
  /** One rewind; {@code deathSave} is true when a killing blow spent it rather than the player. */
  public record Return(Loc departure, Loc mark, long castAt, long markAt, boolean deathSave) {
    public boolean rewound(long at) {
      return at >= markAt && at <= castAt;
    }
  }

  @FunctionalInterface
  public interface Observer {
    void accept(PlayerRef player, Return path, boolean landed);
  }

  private final List<Observer> observers = new java.util.concurrent.CopyOnWriteArrayList<>();

  public Subscription observe(Observer observer) {
    observers.add(observer);
    return () -> observers.remove(observer);
  }

  private void notifyObservers(PlayerRef player, Return path, boolean landed) {
    for (Observer observer : observers) {
      try {
        observer.accept(player, path, landed);
      } catch (RuntimeException error) {
        AdaptApi.log().error("Second Chance mutation failed", error);
      }
    }
  }

  private void returnTo(PlayerRef p, ChronosRecallHistory.Snapshot snapshot, double savedHealth) {
    Loc destination = ChronosRecallHistory.toLocation(snapshot, p.world());
    if (jump.pending(p.uuid()) || !destination.sameWorld(p.location()) || !canInteract(p, destination)) {
      return;
    }
    Return path = new Return(p.location(), destination, System.currentTimeMillis(), snapshot.timestamp(),
        savedHealth > 0D);
    notifyObservers(p, path, false);
    jump.start(p, snapshot, savedHealth, (player, from, to) -> {
      landed(player, from, to);
      notifyObservers(player, path, true);
    });
  }

  private Subscription triggerHook = Subscription.NONE;
  public static final Id ID = Id.adapt("chronos/upgrade/second_chance");

  private static final DataKey<String> DEBT_STAMP = DataKey.adapt("chronos_second_chance_debt", DataCodecs.STRING);

  public final ChronosRecallHistory history = new ChronosRecallHistory(playerState(), playerState());
  private final RideTracker rides = new RideTracker(playerState(), (EntityRef vehicle) -> true,
      (PlayerRef rider, EntityRef vehicle, double distance) -> capture(rider));
  private final ChronosHourglass hourglass = new ChronosHourglass(this, playerState());
  private final ChronosRewindJump jump = new ChronosRewindJump(playerState());
  public final ChronosDebt debt = new ChronosDebt(DEBT_STAMP, playerState(), playerState(), new ChronosDebt.Hooks() {
    @Override
    public void pay(PlayerRef player, double damage) {
      if (!ChronosDebt.redirected(player, damage)) {
        applyPlayerDamage(player, damage);
      }
    }

    @Override
    public void deferred(PlayerRef player, double amount) {
      addStat(player, "chronos.second-chance.damage-deferred", amount);
    }

    @Override
    public void paid(PlayerRef player, double damage, boolean cleared) {
      cue(player.location().add(0D, 1D, 0D), FxCue.of(ChronosCues.DEBT), FxPriority.TRAIL, FxKind.AESTHETIC, player,
          (FxEmitter cueFx) -> cueFx.particle(Particles.SOUL, cleared ? 6 : 2, 0D, 0.1D, 0D, 0.2D, 0.02D));
    }
  });

  public SecondChance() {
    super(ID);
    registerConfiguration(Config.class);
    needs(PlatformNeed.emulatedFeature(EngineFeature.PLAYER_INPUT));
    setIcon(Id.minecraft("recovery_compass"));
    setInterval(1000);
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, CommonPreferences.DEATH_SAVE_PRIORITY, ChronosRewind.CLOCK_SOUNDS);
  }


  @Override
  public int defaultOrder() {
    return 1;
  }

  @Override
  public boolean protectsFromDamage(EntityDamageEvent event) {
    return event.entity() instanceof PlayerRef player && hourglass.isInvulnerable(player.uuid(), System.currentTimeMillis());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getRewindMillis(level), 1), 1);
    statLore(v, TextFormat.RED, "* ", Format.duration(getCooldownMillis(level), 1), 2);
    statLore(v, Format.duration(getConfig().invulnerabilityMillis, 1), 3);
    statLore(v, Format.pc(getDeferShare(level), 0), 4);
    statLore(v, Format.pc(getConfig().saveHealthShare, 0), 5);
  }

  @Override
  protected void onRuntimeActivated() {
    debt.start();
    triggerHook = ChronosRewind.PRESSES.fallback(this, this::triggered);
  }

  @Override
  public void unregister() {
    debt.stop();
    triggerHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    capture(e.player());
  }

  /** Bukkit fires no move event for a passenger of a living mount they do not steer, so the tick samples rides. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityMountEvent e) {
    if (e.entity() instanceof PlayerRef p && hasActiveAdaptation(p)) {
      rides.mounted(p, e.mount());
    }
  }

  private void capture(PlayerRef p) {
    int level = jump.pending(p.uuid()) ? 0 : getActiveLevel(p);
    if (level > 0) {
      history.capture(p, getConfig().snapshotIntervalMillis, getRewindMillis(level) + 2000L);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef p = e.player();
    if (!jump.pending(p.uuid()) && e.to() != null && getActiveLevel(p) > 0) {
      history.reset(p, e.to());
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    history.forget(id);
    hourglass.forget(id);
    jump.forget(id);
    debt.quit(e.player());
  }

  @Handle
  public void on(PlayerJoinEvent e) {
    debt.restore(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    debt.cancel(e.player());
  }

  /** HIGH, ahead of the death saves; with Borrowed Time also active only the difference is held here. */
  @Handle(priority = EventPriority.HIGH)
  public void defer(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || e.isCancelled() || debt.isPaying()) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    double share = getDeferShare(level);
    double borrowed = borrowedTimeShare(p);
    double own = borrowed >= share ? 0D : (share - borrowed) / (1D - borrowed);
    debt.defer(p, e, own, getConfig().deferMinimumDamage, getConfig().deferPaybackPulses);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void finishDamage(EntityDamageEvent e) {
    debt.finish(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef p = e.player();
    if (!BindingRoute.vanilla(p, ChronosDeclarations.TRIGGER) || !p.isSneaking() || KineticsMassShift.claimsSwap(p)) {
      return;
    }
    Adaptation.BlockActionContext context = resolveInteractContext(p, p.location());
    if (context == null) {
      return;
    }

    ChronosGesture.use(e);
    trigger(p, context);
  }

  private boolean triggered(PlayerRef p) {
    Adaptation.BlockActionContext context = resolveInteractContext(p, p.location());
    if (context == null) {
      return false;
    }
    trigger(p, context);
    return true;
  }

  private void trigger(PlayerRef p, Adaptation.BlockActionContext context) {
    REWINDS.run(this, p, (PlayerRef pressed) -> rewindNow(pressed, context));
  }

  private void rewindNow(PlayerRef p, Adaptation.BlockActionContext context) {
    ChronosRecallHistory.Snapshot snapshot = history.find(p, getRewindMillis(context.level()));
    boolean possible = snapshot != null && !jump.pending(p.uuid());
    long left = ChronosHourglassGuard.DEATH_SAVE.remaining(p, System.currentTimeMillis());
    if (possible && ChronosBottle.buyRecharge(p, ChronosBottle.CostKind.RECALL, left)) {
      reduceCooldown(p, left);
    }
    long now = System.currentTimeMillis();
    boolean ready = possible && ChronosHourglassGuard.DEATH_SAVE.isReady(p, now);
    long cooldownMillis = ready ? ChronosInstantRecall.scaled(p, getCooldownMillis(context.level())) : 0L;
    if (!ready || !ChronosHourglassGuard.DEATH_SAVE.activate(p, now, cooldownMillis)) {
      if (clockSounds(p)) {
        ChronosSoundFX.playClockReject(this, p);
      }
      return;
    }
    ChronosHourglass.showCooldown(p.uuid(), this, now, cooldownMillis);
    returnTo(p, snapshot, 0D);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    tryPreventDeath(e);
  }

  public void tryPreventDeath(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p)) {
      return;
    }

    long now = System.currentTimeMillis();
    if (hourglass.isInvulnerable(p.uuid(), now)) {
      e.setCancelled(true);
      return;
    }

    int level = getActiveLevel(p);
    if (p.health() - e.finalDamage() > 0D || level <= 0) {
      return;
    }

    long cooldownMillis = getCooldownMillis(level);
    if (!ChronosHourglassGuard.DEATH_SAVE.activate(p, now, cooldownMillis)) {
      return;
    }
    double savedHealth = Math.max(0.5D, Math.min(p.health(), p.maxHealth() * getConfig().saveHealthShare));
    hourglass.save(p, e, new ChronosHourglass.Save(savedHealth, getConfig().invulnerabilityMillis,
        cooldownMillis, getConfig().enemySlowRadius, getConfig().enemySlowTicks, getConfig().enemySlowAmplifier), now);
    LingeringSound lingering = linger(p);
    AdaptApi.scheduler().runEntity(p, lingering::stop, (int) Math.max(1L, getConfig().invulnerabilityMillis / 50L));
    addStat(p, "chronos.second-chance.saves", 1);
    ChronosRecallHistory.Snapshot snapshot = history.find(p, getRewindMillis(level));
    if (snapshot != null) {
      returnTo(p, snapshot, savedHealth);
    }
  }

  @Override
  public void onTick() {
    hourglass.prune(System.currentTimeMillis());
    debt.tick();
    rides.tick(this::withPlayerThread);
  }

  private void landed(PlayerRef p, Loc departure, Loc destination) {
    debt.cancel(p);
    ChronosBorrowedTime borrowed = ChronosBorrowedTime.of(getSkill());
    if (borrowed != null) {
      borrowed.cancelDebt(p);
    }
    ChronosRewind.showHistory(this, p, history.trail(p.uuid()), departure);
    if (clockSounds(p)) {
      ChronosSoundFX.playRewindFinish(this, p);
    }
    history.reset(p, p.location());
    addStat(p, "chronos.second-chance.rewinds", 1);
    cue(p, MutationCue.BOON);
  }

  /**
   * Takes up to {@code millis} off the running rewind and death-save charge and returns the time taken; the caller
   * enforces any per-rewind cap.
   */
  public long reduceCooldown(PlayerRef player, long millis) {
    return reduceCooldown(player, millis, 0L);
  }

  /** As {@link #reduceCooldown(PlayerRef, long)}, never leaving less than {@code floorMillis} of the charge. */
  public long reduceCooldown(PlayerRef player, long millis, long floorMillis) {
    long now = System.currentTimeMillis();
    long left = ChronosHourglassGuard.DEATH_SAVE.remaining(player, now);
    if (millis <= 0L || left <= 0L || left == Long.MAX_VALUE) {
      return 0L;
    }
    long taken = Math.min(millis, left - Math.max(0L, floorMillis));
    if (taken <= 0L) {
      return 0L;
    }
    long until = now + left - taken;
    player.data().set(ChronosHourglassGuard.DEATH_SAVE.deadlineKey(), until);
    ChronosHourglassGuard guard = hourglassGuard();
    if (guard != null) {
      guard.deadlineMoved(player.uuid(), until);
    } else {
      ChronosHourglass.retime(player.uuid(), until);
    }
    return taken;
  }

  private @Nullable ChronosHourglassGuard hourglassGuard() {
    for (Adaptation<?> adaptation : getSkill().getAdaptations()) {
      if (adaptation instanceof ChronosHourglassGuard guard) {
        return guard;
      }
    }
    return null;
  }

  /**
   * The lowest health share the player held between {@code fromMillis} and {@code toMillis} in the rewind history;
   * their health share now when no sample falls in that window.
   */
  public double lowestHealth(PlayerRef player, long fromMillis, long toMillis) {
    double maxHealth = Math.max(1.0E-6D, player.maxHealth());
    double lowest = Double.MAX_VALUE;
    Deque<ChronosRecallHistory.Snapshot> trail = history.trail(player.uuid());
    if (trail != null) {
      for (ChronosRecallHistory.Snapshot snapshot : trail) {
        if (snapshot.timestamp() >= fromMillis && snapshot.timestamp() <= toMillis) {
          lowest = Math.min(lowest, snapshot.health() / maxHealth);
        }
      }
    }
    double share = lowest == Double.MAX_VALUE ? player.health() / maxHealth : lowest;
    return Math.max(0D, Math.min(1D, share));
  }

  /**
   * Sends the player back to {@code snapshot} as the rewind does: position, then health, hunger and fire once landed.
   * Nothing happens across worlds, where they may not interact, or while a rewind is in flight.
   */
  public void restore(PlayerRef player, ChronosRecallHistory.Snapshot snapshot) {
    Loc destination = ChronosRecallHistory.toLocation(snapshot, player.world());
    if (jump.pending(player.uuid()) || !destination.sameWorld(player.location()) || !canInteract(player, destination)) {
      return;
    }
    jump.start(player, snapshot, 0D, (PlayerRef landed, Loc from, Loc to) -> history.reset(landed, landed.location()));
  }

  private double borrowedTimeShare(PlayerRef p) {
    ChronosBorrowedTime borrowed = ChronosBorrowedTime.of(getSkill());
    return borrowed == null ? 0D : Math.min(0.99D, borrowed.deferShare(p));
  }

  double getDeferShare(int level) {
    return Math.max(0D, Math.min(0.9D, getConfig().deferShareBase + (level * getConfig().deferSharePerLevel)));
  }

  private boolean clockSounds(PlayerRef p) {
    return preferenceEnabled(p, ChronosRewind.CLOCK_SOUNDS);
  }

  public long getRewindMillis(int level) {
    return (long) ((getConfig().rewindSecondsBase + (level * getConfig().rewindSecondsPerLevel)) * 1000D);
  }

  long getCooldownMillis(int level) {
    return Math.max(getConfig().minimumCooldownMillis,
        getConfig().cooldownMillisBase - (level * getConfig().cooldownMillisPerLevel));
  }

  @ConfigDescription("One charged rewind to a few seconds ago: sneak and swap hands to use it, or a killing blow uses it for you.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "How far back the rewind goes before level scaling, in seconds.", impact = "Higher values rewind further.")
    double rewindSecondsBase = 3;
    @ConfigDoc(value = "Seconds added to the rewind per level.", impact = "Higher values rewind further at higher levels.")
    double rewindSecondsPerLevel = 1;
    @ConfigDoc(value = "Milliseconds between two recorded positions.", impact = "Lower values land the rewind more precisely at more cost.")
    int snapshotIntervalMillis = 100;
    @ConfigDoc(value = "Charge cooldown before level scaling, in milliseconds.", impact = "Higher values make the rewind rarer.")
    long cooldownMillisBase = 240000;
    @ConfigDoc(value = "Charge cooldown removed per level, in milliseconds.", impact = "Higher values recharge faster at higher levels.")
    long cooldownMillisPerLevel = 40000;
    @ConfigDoc(value = "Shortest charge cooldown at any level, in milliseconds.", impact = "Lower values allow more frequent rewinds.")
    long minimumCooldownMillis = 90000;
    @ConfigDoc(value = "Most health a killing blow's save leaves, as a share of your maximum health; the save never leaves more than you had before the blow.", impact = "Higher values leave you healthier after a save.")
    double saveHealthShare = 0.5;
    @ConfigDoc(value = "Invulnerability after a killing blow is stopped, in milliseconds.", impact = "Higher values protect you longer.")
    long invulnerabilityMillis = 2500;
    @ConfigDoc(value = "Radius in blocks of the slow on nearby enemies after a killing blow.", impact = "Higher values slow enemies from further away; capped at 12.")
    double enemySlowRadius = 6;
    @ConfigDoc(value = "Duration of that slow, in ticks.", impact = "Higher values keep enemies slowed longer.")
    int enemySlowTicks = 60;
    @ConfigDoc(value = "Slowness amplifier on nearby enemies.", impact = "Higher values slow enemies more.")
    int enemySlowAmplifier = 2;
    @ConfigDoc(value = "Share of each hit owed later instead, before level scaling.", impact = "Higher values move more of each hit into later pulses.")
    double deferShareBase = 0.05;
    @ConfigDoc(value = "Share of each hit owed later added per level.", impact = "Higher values defer more at higher levels; capped at 0.9.")
    double deferSharePerLevel = 0.1;
    @ConfigDoc(value = "Smallest hit that is partly owed later.", impact = "Higher values leave small hits whole.")
    double deferMinimumDamage = 1;
    @ConfigDoc(value = "One-second pulses the owed damage is paid over.", impact = "Higher values spread the debt thinner over a longer time.")
    int deferPaybackPulses = 10;
  }
}
