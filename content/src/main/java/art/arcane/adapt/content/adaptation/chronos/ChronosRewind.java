/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.PressChain;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.skill.ChronosDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerRespawnEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class ChronosRewind extends SimpleAdaptation<ChronosRewind.Config> {
  public static final Id ID = Id.adapt("chronos/rewind");
  public static final PlayerPreference<CommonPreferences.Toggle> CLOCK_SOUNDS = CommonPreferences.toggle("clock-sounds", Text.key("adapt.chronos.preferences.chronosrewind.clock-sounds"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> CLOCK = CommonPreferences.toggle("require-clock", Text.key("adapt.chronos.preferences.preference_chronosrewind_clock"), CommonPreferences.Toggle.OFF);

  /**
   * The Chronos Trigger press on a key of its own: signatures take it ahead of Rewind, Second Chance answers when
   * Rewind passes, and recall watchers hear every press.
   */
  public static final PressChain PRESSES = new PressChain();
  public enum Rescue {
    MANUAL(0), CRITICAL(0.25), HALF(0.5);

    final double fraction;

    Rescue(double fraction) {
      this.fraction = fraction;
    }

    boolean crossed(double health, double maximum, double damage) {
      double threshold = maximum * fraction;
      return health > threshold && health - damage > 0 && health - damage <= threshold;
    }
  }

  public static final PlayerPreference<Rescue> RESCUE = PlayerPreference.of("rescue", Rescue.class, Rescue.CRITICAL);
  private static final Id CLOCK_ITEM = Id.minecraft("clock");
  private Subscription triggerKey = Subscription.NONE;
  private final Map<UUID, RewindSnapshot> snapshots = playerState();
  /** The one rescue cooldown Rewind and the abilities that share it read and start; ends at epoch milliseconds. */
  private static final Map<UUID, Long> SHARED_COOLDOWNS = new ConcurrentHashMap<>();
  private final Map<UUID, Boolean> cooldownReadyNotify = playerState();
  private final Map<UUID, RewindSnapshot> pendingRewinds = playerState();
  private final Map<UUID, ChronosRewindTrail> trails = playerState();
  private final Map<UUID, Long> tracing = playerState();
  private final Map<UUID, Backstep.Way> backsteps = playerState();
  private final Map<UUID, RewindShadows.Mark> markShades = playerState();
  private final KernelGrants trace = new KernelGrants(ChronosTraceKernel.ID, null);

  public ChronosRewind() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("ender_eye"));
    setInterval(1000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("ender_eye"))
        .key("challenge_chronos_rewind_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("recovery_compass"))
            .key("challenge_chronos_rewind_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_chronos_rewind_50", "chronos.rewind.rewinds", 50, 350);
    registerMilestone("challenge_chronos_rewind_500", "chronos.rewind.rewinds", 500, 1400);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return BindingRoute.preferences(List.of(CommonPreferences.ENABLED, CLOCK_SOUNDS, CLOCK, RESCUE), CLOCK);
  }

  @Override
  public String getDescription() {
    return KernelGrants.available() ? Text.key("adapt.chronos.rewind.description_trace").resolve() : super.getDescription();
  }

  @Override
  public String getUsage() {
    return KernelGrants.available() ? Text.key("adapt.chronos.rewind.usage_trace").resolve() : super.getUsage();
  }

  @Override
  public void addStats(int level, StatLines v) {
    if (KernelGrants.available()) {
      statLore(v, TextFormat.YELLOW, "* ", Format.duration(historyMillis(), 1), Text.key("adapt.chronos.rewind.lore_history"));
    } else {
      statLore(v, Format.duration(getConfig().snapshotWindowMillis, 1), 1);
    }
    statLore(v, TextFormat.RED, "* ", Format.duration(getCooldownMillis(level), 1), 2);
    if (getConfig().hungerCost > 0) {
      statLore(v, TextFormat.RED, "* ", getConfig().hungerCost, Text.key("adapt.chronos.rewind.lore_cost_hunger"));
    }
  }

  /** Whether the shared rescue cooldown is running for the player. */
  public static boolean onSharedCooldown(PlayerRef player) {
    return SHARED_COOLDOWNS.getOrDefault(player.uuid(), 0L) > System.currentTimeMillis();
  }

  /** Starts the shared rescue cooldown for {@code millis}, never shortening one already running. */
  public static void startSharedCooldown(PlayerRef player, long millis) {
    if (millis > 0L) {
      SHARED_COOLDOWNS.merge(player.uuid(), System.currentTimeMillis() + millis, Math::max);
    }
  }

  private long getCooldownMillis(int level) {
    return Math.max(getConfig().minimumCooldownMillis,
        getConfig().baseCooldownMillis - (Math.max(1, level) * getConfig().cooldownReductionPerLevelMillis));
  }

  /** How long after a rewind a press still steps back, for a player who owns Backstep. */
  public long getBackstepWindowMillis() {
    return Math.max(0L, getConfig().backstepWindowMillis);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    snapshots.remove(id);
    endMark(id);
    cooldownReadyNotify.remove(id);
    pendingRewinds.remove(id);
    trails.remove(id);
    tracing.remove(id);
    trace.forget(id);
    ChronosGesture.forget(id);
  }

  /**
   * Any teleport ends the recorded way, so a Backstep cannot undo another plugin's teleport. Rewind's own teleports
   * land before {@code remember} opens the next Backstep, and a Backstep removes its way before it teleports.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    trails.remove(e.player().uuid());
    RewindSnapshot mark = snapshots.get(e.player().uuid());
    if (mark != null && !pendingRewinds.containsKey(e.player().uuid())) {
      mark.route().clear();
    }
    backsteps.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    RewindSnapshot mark = snapshots.get(e.player().uuid());
    if (mark != null && e.to() != null && !pendingRewinds.containsKey(e.player().uuid())) {
      mark.route().recordStep(e.to(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    forgetWay(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    forgetWay(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerRespawnEvent e) {
    trails.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef p && tracing.getOrDefault(p.uuid(), 0L) > System.currentTimeMillis()) {
      e.setCancelled(true);
    }
  }

  /** Leave lethal hits to Hourglass Guard. Wait for the hit to settle before touching health or food. */
  @Handle(priority = EventPriority.MONITOR)
  public void rescue(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || e.finalDamage() <= 0 || !hasActiveAdaptation(p)) {
      return;
    }
    Rescue mode = preference(p, RESCUE);
    if (!mode.crossed(p.health(), p.maxHealth(), e.finalDamage())) {
      return;
    }
    UUID id = p.uuid();
    ChronosRewindTrail route = trails.get(id);
    if (route == null || route.oldest() == null) {
      return;
    }
    AdaptApi.scheduler().runEntity(p, () -> {
      long now = System.currentTimeMillis();
      int level = getActiveInteractLevel(p, p.location());
      if (!p.isOnline() || p.isDead() || level <= 0 || trails.get(id) != route || p.health() <= 0
          || p.health() > p.maxHealth() * mode.fraction || SHARED_COOLDOWNS.getOrDefault(id, 0L) > now
          || pendingRewinds.containsKey(id) || tracing.containsKey(id) || preference(p, RESCUE) != mode) {
        return;
      }
      RewindSnapshot mark = snapshots.get(id);
      if (mark != null && mark.expiresAt() > now && mark.health() > p.health()) {
        performRewind(p, mark);
        return;
      }
      ChronosRewindTrail.Sample start = route.oldest();
      if (start == null || start.health() <= p.health() || !start.world().equals(worldKey(p))) {
        return;
      }
      if (KernelGrants.available()) {
        traceBack(p, level);
      } else {
        Loc at = new Loc(p.world(), start.x(), start.y(), start.z(), start.yaw(), start.pitch());
        RewindSnapshot rescue = new RewindSnapshot(at, start.health(), p.foodLevel(), now + 1000, route);
        snapshots.put(id, rescue);
        performRewind(p, rescue);
      }
    }, 1L);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef p && tracing.getOrDefault(p.uuid(), 0L) > System.currentTimeMillis()) {
      e.setCancelled(true);
    }
  }

  /** The recorded way ends here, and a trace still running stops where it is. */
  private void forgetWay(PlayerRef p) {
    trails.remove(p.uuid());
    snapshots.remove(p.uuid());
    endMark(p.uuid());
    pendingRewinds.remove(p.uuid());
    backsteps.remove(p.uuid());
    if (tracing.remove(p.uuid()) != null) {
      trace.sync(p, null);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    setInterval(Math.max(50L, getConfig().traceSampleMillis));
    triggerKey = BindingRoute.on(ChronosDeclarations.TRIGGER, (PlayerRef p) -> PRESSES.reaches(p, this),
        (PlayerRef p) -> PRESSES.offer(this, p, this::triggered));
  }

  @Override
  public void unregister() {
    triggerKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef p = e.player();
    if (!BindingRoute.vanilla(p, ChronosDeclarations.TRIGGER) || !p.isSneaking() || BindingRoute.inputOn(this, p, CLOCK)
        && !holdsClock(p)) {
      return;
    }

    Adaptation.BlockActionContext context = resolveInteractContext(p, p.location());
    if (context == null) {
      return;
    }

    ChronosGesture.use(e);
    trigger(p, context.level());
  }

  private boolean triggered(PlayerRef p) {
    Adaptation.BlockActionContext context = resolveInteractContext(p, p.location());
    if (context == null) {
      return false;
    }
    trigger(p, context.level());
    return true;
  }

  private static boolean holdsClock(PlayerRef p) {
    return p.inventory().mainHand().type().equals(CLOCK_ITEM) || p.inventory().offHand().type().equals(CLOCK_ITEM);
  }

  private void trigger(PlayerRef p, int level) {
    if (stepBack(p)) {
      return;
    }
    if (KernelGrants.available()) {
      traceBack(p, level);
      return;
    }
    UUID id = p.uuid();
    long now = System.currentTimeMillis();

    RewindSnapshot snapshot = snapshots.get(id);
    if (snapshot != null && snapshot.expiresAt() > now) {
      performRewind(p, snapshot);
      return;
    }

    long cooldownUntil = SHARED_COOLDOWNS.getOrDefault(id, 0L);
    if (cooldownUntil > now) {
      reject(p);
      return;
    }

    RewindSnapshot mark = new RewindSnapshot(p.location(), p.health(), p.foodLevel(),
        now + Math.max(1000L, getConfig().snapshotWindowMillis), new ChronosRewindTrail());
    mark.route().recordStep(mark.location(), now);
    snapshots.put(id, mark);
    endMark(id);
    markShades.put(id, RewindShadows.mark(this, p, mark.location(), (int) ((mark.expiresAt() - now) / 50L)));

    if ((getConfig().playClockSounds && preferenceEnabled(p, CLOCK_SOUNDS))) {
      ChronosSoundFX.playRewindStart(this, p);
    }

  }

  /** Backstep: a press inside the window after a rewind goes back where the rewind left from. */
  private boolean stepBack(PlayerRef p) {
    Backstep.Way way = backsteps.remove(p.uuid());
    if (way == null || !way.open(System.currentTimeMillis()) || tracing.containsKey(p.uuid())
        || !p.location().sameWorld(way.departure())) {
      return false;
    }
    Loc from = p.location();
    p.teleport(way.departure(), TeleportCause.PLUGIN);
    departFx(this, p, from, way.departure());
    p.setFallDistance(0);
    return true;
  }

  private void endMark(UUID id) {
    RewindShadows.Mark shade = markShades.remove(id);
    if (shade != null) {
      shade.end();
    }
  }

  private void reject(PlayerRef p) {
    if ((getConfig().playClockSounds && preferenceEnabled(p, CLOCK_SOUNDS))) {
      ChronosSoundFX.playClockReject(this, p);
    }
    cue(p.location().add(0, 1.2, 0), FxCue.of(ChronosCues.REWIND_FIZZLE), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p,
        (FxEmitter cueFx) -> cueFx.burst(Particles.SMOKE, 3, 0.15D));
  }

  private void performRewind(PlayerRef p, RewindSnapshot snapshot) {
    UUID id = p.uuid();
    int hungerCost = Math.max(0, getConfig().hungerCost);
    if (hungerCost > 0 && p.foodLevel() < hungerCost) {
      reject(p);
      return;
    }

    Loc destination = snapshot.location();
    if (!p.location().sameWorld(destination) || !RiftBlinkPath.isSafeDestination(destination, p.height())) {
      reject(p);
      return;
    }

    if (pendingRewinds.putIfAbsent(id, snapshot) != null) {
      return;
    }

    boolean scheduled = AdaptApi.scheduler().runEntity(p, () -> beginScheduledRewind(p, snapshot, destination, hungerCost));
    if (!scheduled) {
      pendingRewinds.remove(id, snapshot);
      reject(p);
    }
  }

  private void beginScheduledRewind(PlayerRef p, RewindSnapshot snapshot, Loc destination, int hungerCost) {
    UUID id = p.uuid();
    if (!p.isOnline() || p.isDead() || pendingRewinds.get(id) != snapshot
        || snapshots.get(id) != snapshot || snapshot.expiresAt() <= System.currentTimeMillis()) {
      pendingRewinds.remove(id, snapshot);
      return;
    }

    Adaptation.BlockActionContext sourceContext = resolveInteractContext(p, p.location());
    Adaptation.BlockActionContext destinationContext = resolveInteractContext(p, destination);
    int level = scheduledRewindLevel(sourceContext, destinationContext);
    if (level <= 0 || (hungerCost > 0 && p.foodLevel() < hungerCost)) {
      pendingRewinds.remove(id, snapshot);
      reject(p);
      return;
    }

    Loc departure = p.location();
    snapshot.route().recordStep(departure, System.currentTimeMillis());
    endMark(id);
    CompletableFuture<Boolean> teleport;
    try {
      teleport = p.teleport(destination, TeleportCause.PLUGIN);
    } catch (RuntimeException error) {
      pendingRewinds.remove(id, snapshot);
      AdaptApi.log().error("Chronos Rewind could not start a teleport for " + id + ".", null);
      AdaptApi.log().error("ChronosRewind failed", error);
      reject(p);
      return;
    }

    if (teleport == null) {
      pendingRewinds.remove(id, snapshot);
      reject(p);
      return;
    }
    teleport.whenComplete((success, failure) ->
        finishScheduledRewind(p, snapshot, departure, destination, hungerCost, level, success, failure));
  }

  private void finishScheduledRewind(
      PlayerRef p,
      RewindSnapshot snapshot,
      Loc departure,
      Loc destination,
      int hungerCost,
      int level,
      Boolean success,
      Throwable failure
  ) {
    UUID id = p.uuid();
    if (failure != null) {
      AdaptApi.log().error("Chronos Rewind teleport failed for " + id + ".", null);
      AdaptApi.log().error("ChronosRewind failed", failure);
    }

    Runnable completion = () -> {
      boolean operationOwned = pendingRewinds.remove(id, snapshot);
      if (!shouldCommitRewind(success, failure, operationOwned)
          || !p.isOnline() || p.isDead()) {
        return;
      }

      if (!snapshots.remove(id, snapshot)) {
        return;
      }

      long cooldownStart = System.currentTimeMillis();
      long cooldownMillis = getCooldownMillis(level);
      SHARED_COOLDOWNS.put(id, cooldownStart + cooldownMillis);
      HudStatus.cooldown(id, this, cooldownStart, cooldownMillis);
      cooldownReadyNotify.put(id, true);
      applySuccessfulRewind(p, snapshot, departure, destination, hungerCost, level);
    };
    boolean scheduled = AdaptApi.scheduler().runEntity(p, completion);
    if (!scheduled) {
      if (AdaptApi.scheduler().owns(p)) {
        completion.run();
      } else if (failure != null || !Boolean.TRUE.equals(success)) {
        pendingRewinds.remove(id, snapshot);
      }
    }
  }

  private void applySuccessfulRewind(
      PlayerRef p,
      RewindSnapshot snapshot,
      Loc departure,
      Loc destination,
      int hungerCost,
      int level
  ) {
    if (departure.sameWorld(destination)) {
      RewindShadows.play(this, p, snapshot.route().history());
    }
    remember(p, departure);

    if (p.health() < snapshot.health()) {
      p.setHealth(Math.min(p.maxHealth(), snapshot.health()));
    }

    if (p.foodLevel() < snapshot.foodLevel()) {
      p.setFoodLevel(Math.min(20, snapshot.foodLevel()));
    }

    if (hungerCost > 0) {
      p.setFoodLevel(Math.max(0, p.foodLevel() - hungerCost));
    }
    clearBorrowedDebt(p);

    p.setFallDistance(0);

    if ((getConfig().playClockSounds && preferenceEnabled(p, CLOCK_SOUNDS))) {
      ChronosSoundFX.playRewindFinish(this, p);
    }

    addStat(p, "chronos.rewind.rewinds", 1);
    xp(p, destination, getConfig().xpOnRewind + (level * getConfig().xpPerLevel));
  }

  /**
   * Modded Rewind: the player runs back along their last {@code historyMillis} in {@code traceTicks}, predicted by the
   * client through {@link ChronosTraceKernel}, untouchable on the way, and lands with the health they had then.
   */
  private void traceBack(PlayerRef p, int level) {
    UUID id = p.uuid();
    long now = System.currentTimeMillis();
    int hungerCost = Math.max(0, getConfig().hungerCost);
    ChronosRewindTrail trail = trails.get(id);
    ChronosRewindTrail.Sample oldest = trail == null ? null : trail.oldest();
    if (SHARED_COOLDOWNS.getOrDefault(id, 0L) > now || tracing.containsKey(id) || oldest == null
        || !oldest.world().equals(worldKey(p)) || hungerCost > 0 && p.foodLevel() < hungerCost) {
      reject(p);
      return;
    }

    Loc destination = new Loc(p.world(), oldest.x(), oldest.y(), oldest.z(), oldest.yaw(), oldest.pitch());
    if (!canInteract(p, destination) || !RiftBlinkPath.isSafeDestination(destination, p.height())) {
      reject(p);
      return;
    }
    int ticks = Math.max(1, getConfig().traceTicks);
    List<Vec3> path = trail.reversePath(p.location().position(), now, ChronosTraceKernel.MAX_POINTS);
    trails.remove(id);
    long cooldownMillis = getCooldownMillis(level);
    SHARED_COOLDOWNS.put(id, now + cooldownMillis);
    HudStatus.cooldown(id, this, now, cooldownMillis);
    cooldownReadyNotify.put(id, true);
    long until = now + (ticks + getConfig().traceProtectionTicks + 2L) * 50L;
    tracing.put(id, until);
    if (getConfig().playClockSounds && preferenceEnabled(p, CLOCK_SOUNDS)) {
      ChronosSoundFX.playRewindStart(this, p);
    }

    RewindShadows.play(this, p, trail.history());
    trace.sync(p, ChronosTraceKernel.tuning(level, path, ticks));
    boolean predicted = MotionLedger.port().enter(p, ChronosTraceKernel.ID, ChronosTraceKernel.TRACING, Vec3.ZERO);
    Loc departure = p.location();
    if (!AdaptApi.scheduler().runEntity(p, () -> arriveBack(p, oldest, departure, destination, hungerCost, level, until),
        predicted ? ticks + 2L : 1L)) {
      tracing.remove(id, until);
    }
  }

  /** The trace is over: a client that did not run it is put on the end by teleport, and the old health returns. */
  private void arriveBack(PlayerRef p, ChronosRewindTrail.Sample oldest, Loc departure, Loc destination, int hungerCost,
      int level, long until) {
    UUID id = p.uuid();
    if (!p.isOnline() || p.isDead() || tracing.getOrDefault(id, 0L) != until || !p.location().sameWorld(destination)) {
      return;
    }
    Runnable landed = () -> {
      if (p.isOnline() && !p.isDead() && p.location().sameWorld(destination)
          && tracing.replace(id, until, System.currentTimeMillis() + getConfig().traceProtectionTicks * 50L)) {
        finishTrace(p, oldest, departure, destination, hungerCost, level);
      }
    };
    if (p.location().position().distanceSquared(destination.position()) <= 2.25D) {
      landed.run();
      return;
    }
    if (!canInteract(p, destination) || !RiftBlinkPath.isSafeDestination(destination, p.height())) {
      tracing.remove(id, until);
      return;
    }
    CompletableFuture<Boolean> teleport;
    try {
      teleport = p.teleport(destination, TeleportCause.PLUGIN);
    } catch (RuntimeException failure) {
      tracing.remove(id, until);
      AdaptApi.log().error("Chronos Rewind could not finish the trace for " + id, failure);
      return;
    }
    if (teleport == null) {
      tracing.remove(id, until);
      return;
    }
    teleport.whenComplete((success, failure) -> {
      if (failure != null || !Boolean.TRUE.equals(success) || !AdaptApi.scheduler().runEntity(p, landed)) {
        tracing.remove(id, until);
      }
    });
  }

  private void finishTrace(PlayerRef p, ChronosRewindTrail.Sample oldest, Loc departure, Loc destination,
      int hungerCost, int level) {
    remember(p, departure);
    if (p.health() < oldest.health()) {
      p.setHealth(Math.min(p.maxHealth(), oldest.health()));
    }
    if (hungerCost > 0) {
      p.setFoodLevel(Math.max(0, p.foodLevel() - hungerCost));
    }
    clearBorrowedDebt(p);
    p.setFallDistance(0);
    if (getConfig().playClockSounds && preferenceEnabled(p, CLOCK_SOUNDS)) {
      ChronosSoundFX.playRewindFinish(this, p);
    }
    addStat(p, "chronos.rewind.rewinds", 1);
    xp(p, destination, getConfig().xpOnRewind + (level * getConfig().xpPerLevel));
  }

  public static void showHistory(Adaptation<?> owner, PlayerRef p,
                                 Iterable<ChronosRecallHistory.Snapshot> trail, Loc departure) {
    ChronosRewindTrail poses = new ChronosRewindTrail();
    if (trail != null) {
      for (var sample : trail) {
        poses.recordStep(ChronosRecallHistory.toLocation(sample, p.world()), sample.timestamp());
      }
    }
    poses.recordStep(departure, System.currentTimeMillis());
    RewindShadows.play(owner, p, poses.history());
  }

  private void remember(PlayerRef p, Loc departure) {
    Backstep.Way way = Backstep.after(this, p, departure);
    if (way != null) {
      backsteps.put(p.uuid(), way);
    }
  }

  /** Masterworked: landing back on the mark also wipes the Borrowed Time damage still owed. */
  private void clearBorrowedDebt(PlayerRef p) {
    if (!masterworked(p)) {
      return;
    }
    ChronosBorrowedTime borrowed = ChronosBorrowedTime.of(getSkill());
    if (borrowed != null) {
      borrowed.cancelDebt(p);
    }
  }

  private void sample(PlayerRef p, long now) {
    if (!p.isOnline()) {
      return;
    }
    if (getLevel(p) <= 0) {
      trails.remove(p.uuid());
      return;
    }
    if (p.isDead() || tracing.containsKey(p.uuid())) {
      return;
    }
    Loc at = p.location();
    trails.computeIfAbsent(p.uuid(), (UUID unused) -> new ChronosRewindTrail()).record(new ChronosRewindTrail.Sample(
        now, at.world().key().toString(), at.x(), at.y(), at.z(), at.yaw(), at.pitch(), p.health()),
        historyMillis());
  }

  private long historyMillis() {
    return Math.max(1000L, Math.min(3000L, getConfig().historyMillis));
  }

  private static String worldKey(PlayerRef p) {
    return p.world().key().toString();
  }

  /** The portal burst where the player left and the trail home. */
  public static void departFx(Adaptation<?> owner, PlayerRef cause, Loc departure, Loc destination) {
    Loc departFx = departure.add(0, 1, 0);
    boolean home = departure.sameWorld(destination);
    FxArgs path = home ? ChronosCues.path(departure, destination) : FxArgs.EMPTY;
    ChronosCues.play(owner, departFx, ChronosCues.REWIND, path, FxPriority.TRANSITION, FxKind.AESTHETIC, cause,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 18, 0, 0, 0, 0.35D, 0.04D)
        .particle(Particles.PORTAL, 28, 0, 0, 0, 0.45D, 0.6D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 0.65F));

    if (home) {
      ChronosCues.play(owner, departFx, ChronosCues.REWIND_TRAIL, path, FxPriority.TRAIL, FxKind.AESTHETIC, cause,
          (FxEmitter cueFx) -> ChronosCues.threadRig(owner, departFx, destination.add(0D, 1D, 0D), cause));
    }
  }

  /** The darkness and burst on arrival. */
  public static void arriveFx(Adaptation<?> owner, PlayerRef p) {
    p.setFallDistance(0);
    if (!KernelGrants.available()) {
      p.addEffect(EffectInstance.of(Id.minecraft("darkness"), 35, 0).withAmbient(true).withParticles(false).withIcon(false));
    }
    ChronosCues.play(owner, p.location().add(0, 1, 0), ChronosCues.REWIND_ARRIVE, FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.END_ROD, 10, 0, 0, 0, 0.3D, 0.02D)
        .particle(Particles.REVERSE_PORTAL, 22, 0, 0, 0, 0.4D, 0.05D)
        .particle(Particles.PORTAL, 28, 0, 0, 0, 0.45D, 0.6D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 0.85F));
  }

  static int scheduledRewindLevel(
      Adaptation.BlockActionContext sourceContext,
      Adaptation.BlockActionContext destinationContext
  ) {
    if (sourceContext == null || destinationContext == null) {
      return 0;
    }
    return Math.min(sourceContext.level(), destinationContext.level());
  }

  static boolean shouldCommitRewind(Boolean success, Throwable failure, boolean operationOwned) {
    return operationOwned && failure == null && Boolean.TRUE.equals(success);
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    tracing.entrySet().removeIf((Map.Entry<UUID, Long> entry) -> entry.getValue() <= now);
    List<PlayerProfile> candidates = learnedCandidates(now);
    Set<UUID> learners = candidates.isEmpty() ? Set.of() : new HashSet<>(candidates.size());
    for (PlayerProfile candidate : candidates) {
      PlayerRef p = candidate.player();
      if (p == null || !p.isOnline()) {
        continue;
      }
      learners.add(p.uuid());
      if (AdaptApi.scheduler().owns(p)) {
        sample(p, now);
      } else {
        AdaptApi.scheduler().runEntity(p, () -> sample(p, System.currentTimeMillis()));
      }
    }
    // A revoked grant or unlearned level drops out of the index before its trail can be sampled again.
    trails.keySet().retainAll(learners);
    snapshots.entrySet().removeIf(entry ->
        entry.getValue().expiresAt() <= now
            && pendingRewinds.get(entry.getKey()) != entry.getValue());

    for (UUID id : cooldownReadyNotify.keySet()) {
      PlayerRef p = AdaptApi.platform().host().player(id);
      if (p == null) {
        cooldownReadyNotify.remove(id);
        continue;
      }

      if (SHARED_COOLDOWNS.getOrDefault(id, 0L) <= now && cooldownReadyNotify.remove(id) != null) {
        AdaptApi.scheduler().runEntity(p, () -> {
          if (p.isOnline() && (getConfig().playClockSounds && preferenceEnabled(p, CLOCK_SOUNDS))) {
            ChronosSoundFX.playCooldownReady(this, p);
          }
        });
      }
    }

    SHARED_COOLDOWNS.entrySet().removeIf(entry -> entry.getValue() <= now);
  }

  @ConfigDescription("Rewind a nonlethal hit that crosses your chosen health threshold. Sneak and swap hands to mark and return manually, or use one press on motion-enabled servers.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Play Clock Sounds for the Chronos Rewind adaptation.", impact = "True enables this behavior and false disables it.")
    boolean playClockSounds = true;
    @ConfigDoc(value = "Food points consumed when a rewind completes.", impact = "Higher values make each rewind cost more hunger; 0 disables the cost.")
    int hungerCost = 6;
    @ConfigDoc(value = "Window in milliseconds after marking a snapshot during which the rewind can be completed.", impact = "Higher values give more time to trigger the snap back.")
    long snapshotWindowMillis = 10000;
    @ConfigDoc(value = "Rolling rescue history in milliseconds, capped at three seconds.", impact = "Higher values carry the player further back along their way.")
    long historyMillis = 3000;
    @ConfigDoc(value = "How often to sample the rescue path, in milliseconds.", impact = "Lower values follow the way more closely at a small cost.")
    long traceSampleMillis = 100;
    @ConfigDoc(value = "With the client mod: how long running back takes, in ticks.", impact = "Higher values make the run back slower.")
    int traceTicks = 24;
    @ConfigDoc(value = "With the client mod: ticks after the run back during which the player still takes no damage and is not targeted.", impact = "Higher values give a longer safe moment on arrival.")
    int traceProtectionTicks = 10;
    @ConfigDoc(value = "Base cooldown in milliseconds applied after a completed rewind.", impact = "Higher values force longer waits between rewinds.")
    long baseCooldownMillis = 45000;
    @ConfigDoc(value = "Cooldown reduction in milliseconds per adaptation level.", impact = "Higher values make leveling shorten the cooldown faster.")
    long cooldownReductionPerLevelMillis = 4000;
    @ConfigDoc(value = "Lowest possible cooldown in milliseconds regardless of level.", impact = "Higher values keep a floor under cooldown reduction.")
    long minimumCooldownMillis = 15000;
    @ConfigDoc(value = "XP granted when a rewind completes.", impact = "Higher values grant more skill XP per rewind.")
    double xpOnRewind = 18;
    @ConfigDoc(value = "Extra XP granted per adaptation level on rewind.", impact = "Higher values scale rewind XP with level faster.")
    double xpPerLevel = 3;
    @ConfigDoc(value = "Backstep Mastery: milliseconds after a rewind in which another press goes back where you were.", impact = "Higher values leave longer to step back.")
    long backstepWindowMillis = 3000;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }

  private record RewindSnapshot(Loc location, double health,
                                int foodLevel, long expiresAt, ChronosRewindTrail route) {
  }
}
