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

package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
public class StealthShadowmeld extends SimpleAdaptation<StealthShadowmeld.Config> {
  public static final Id ID = Id.adapt("stealth/shadowmeld");
  public static final PlayerPreference<Gesture> GESTURE = PlayerPreference.of("gesture", Gesture.class, Gesture.AUTOMATIC, List.of(
          new PlayerPreference.Choice<>(Gesture.AUTOMATIC, Text.key("adapt.stealthshadowmeld.preferences.preference_gesture_automatic"), Id.minecraft("leather_boots"), 1),
          new PlayerPreference.Choice<>(Gesture.DOUBLE, Text.key("adapt.stealthshadowmeld.preferences.preference_gesture_double"), Id.minecraft("rabbit_foot"), 1))).labelled(Text.key("adapt.stealthshadowmeld.preferences.preference_gesture"));

  private final Map<UUID, Long> lastArmPress = playerState();
  private final Cooldowns meldXp = cooldowns();
  private static final Set<UUID> MELDED = ConcurrentHashMap.newKeySet();
  private static final Map<Id, Predicate<PlayerInteractEvent>> EXEMPT_INTERACTIONS = new ConcurrentHashMap<>();
  private static final Map<Id, ToDoubleFunction<PlayerRef>> DELAY_SCALES = new ConcurrentHashMap<>();
  private static final Map<UUID, Long> SPARED = new ConcurrentHashMap<>();
  private static final int HARD_MAX_ACTIVE_SESSIONS = 2_048;
  static final long CANDIDATE_SCAN_INTERVAL_MILLIS = 250L;
  static final int MAX_CANDIDATE_VISITS_PER_TICK = 256;
  private static final int MAX_SESSION_VISITS_PER_TICK = 64;

  private final StealthSessionCoordinator<MeldSession> coordinator =
      new StealthSessionCoordinator<>(HARD_MAX_ACTIVE_SESSIONS);
  private final Supplier<StealthSmokePellet> smokePellet;
  private final Supplier<StealthCore> stealth;
  private int candidateCursor;

  public StealthShadowmeld(Supplier<StealthCore> stealth, Supplier<StealthSmokePellet> smokePellet) {
    super(ID);
    this.stealth = Objects.requireNonNull(stealth);
    this.smokePellet = Objects.requireNonNull(smokePellet);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("sculk"));
    setInterval(CANDIDATE_SCAN_INTERVAL_MILLIS);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("black_wool"))
        .key("challenge_stealth_shadowmeld_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("sculk_shrieker"))
            .key("challenge_stealth_shadowmeld_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_stealth_shadowmeld_100", "stealth.shadowmeld.melds", 100, 350);
    registerMilestone("challenge_stealth_shadowmeld_1k", "stealth.shadowmeld.melds", 1000, 1500);
  }

  public static boolean isMelded(UUID playerId) {
    return playerId != null && MELDED.contains(playerId);
  }

  public static boolean isMelded(PlayerRef player) {
    return player != null && MELDED.contains(player.uuid());
  }

  /** Interactions an exemption accepts do not break the meld. */
  public static Subscription exemptInteraction(Id source, Predicate<PlayerInteractEvent> exempt) {
    EXEMPT_INTERACTIONS.put(source, exempt);
    return () -> EXEMPT_INTERACTIONS.remove(source, exempt);
  }

  /** Until {@code untilMillis} the player's interactions and attacks on creatures do not break the meld; attacks on players still do. */
  public static void spare(PlayerRef player, long untilMillis) {
    if (player == null || untilMillis <= AdaptApi.clock().millis()) {
      return;
    }
    if (SPARED.size() >= HARD_MAX_ACTIVE_SESSIONS) {
      long now = AdaptApi.clock().millis();
      SPARED.values().removeIf((Long until) -> until <= now);
    }
    SPARED.merge(player.uuid(), untilMillis, Math::max);
  }

  private static boolean spared(UUID player) {
    Long until = SPARED.get(player);
    return until != null && until > AdaptApi.clock().millis();
  }

  /** Divides the meld delay by every active scale above zero. */
  public static Subscription delayScale(Id source, ToDoubleFunction<PlayerRef> scale) {
    DELAY_SCALES.put(source, scale);
    return () -> DELAY_SCALES.remove(source, scale);
  }

  static long scaledDelay(long delay, double divisor) {
    return divisor > 0D && Double.isFinite(divisor) ? Math.round(delay / divisor) : delay;
  }

  private static double delayDivisor(PlayerRef player) {
    double divisor = 1D;
    for (ToDoubleFunction<PlayerRef> scale : DELAY_SCALES.values()) {
      double value = scale.applyAsDouble(player);
      if (value > 0D && Double.isFinite(value)) {
        divisor *= value;
      }
    }
    return divisor;
  }

  /**
   * Melds the player for {@code ticks} without the sneak gesture or Shadowmeld itself, and mobs hunting them let go;
   * acting or taking damage still breaks it. False when no session can open.
   */
  public boolean meld(PlayerRef player, int ticks) {
    if (player == null || ticks <= 0 || !player.isOnline()) {
      return false;
    }
    MeldSession session = coordinator.get(player.uuid());
    if (session == null) {
      session = new MeldSession(player, player.uuid());
      if (!coordinator.admit(player.uuid(), session)) {
        return false;
      }
    }
    session.forcedUntil = Math.max(session.forcedUntil, AdaptApi.clock().millis() + (ticks * 50L));
    if (!session.melded) {
      enterMeld(session, false);
    }
    StealthSmoke.shakeOff(player, StealthCore.HARD_MAX_STEALTH_RADIUS);
    return true;
  }

  /** {@link #meld} through the registered Shadowmeld, for callers that hold no instance; does nothing when it is not loaded. */
  public static void grant(PlayerRef player, int ticks) {
    StealthShadowmeld shadowmeld = AdaptApi.content().adaptation(ID).filter(StealthShadowmeld.class::isInstance)
        .map(StealthShadowmeld.class::cast).orElse(null);
    if (shadowmeld != null) {
      shadowmeld.meld(player, ticks);
    }
  }

  /** Melds a sneaking player who has Shadowmeld at once, skipping the meld delay. */
  public boolean start(PlayerRef player) {
    if (player == null || !player.isOnline() || !player.isSneaking() || getActiveLevel(player) <= 0) {
      return false;
    }
    MeldSession session = coordinator.get(player.uuid());
    if (session == null) {
      session = new MeldSession(player, player.uuid());
      if (!coordinator.admit(player.uuid(), session)) {
        return false;
      }
    }
    if (!session.melded) {
      enterMeld(session, true);
    }
    return true;
  }

  static long computeMeldDelay(long startMillis, long endMillis, int level, int maxLevel) {
    long start = Math.max(0L, startMillis);
    long end = Math.max(0L, endMillis);
    if (maxLevel <= 1) {
      return end;
    }
    double progress = Math.max(0D, Math.min(1D, (level - 1D) / (maxLevel - 1D)));
    return Math.max(0L, Math.round(start + ((end - start) * progress)));
  }

  /** Detection only stops a meld from forming; once melded, being looked at no longer breaks it. */
  static boolean canRemainEligible(boolean sneaking, boolean undetected, boolean melded) {
    return sneaking && (melded || undetected);
  }

  static CandidateBatch candidateBatch(int candidateCount, int cursor) {
    int safeCount = Math.max(0, candidateCount);
    if (safeCount == 0) {
      return new CandidateBatch(0, 0, 0);
    }

    int start = cursor < 0 || cursor >= safeCount ? 0 : cursor;
    int end = Math.min(safeCount, start + MAX_CANDIDATE_VISITS_PER_TICK);
    int nextCursor = end >= safeCount ? 0 : end;
    return new CandidateBatch(start, end, nextCursor);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, GESTURE);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    endSession(coordinator.get(player.player().uuid()), true);
    lastArmPress.remove(player.player().uuid());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getMeldDelay(level), 2), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking()) {
      MeldSession session = coordinator.get(player.uuid());
      if (session == null || !session.forced()) {
        endSession(session, true);
      }
      return;
    }
    if (preference(player, GESTURE) == Gesture.DOUBLE) {
      long now = AdaptApi.clock().millis();
      Long last = lastArmPress.put(player.uuid(), now);
      if (last == null || now - last > 350L) {
        return;
      }
      lastArmPress.remove(player.uuid());
    }
    startSessionIfEligible(player, true);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerQuitEvent e) {
    endSession(coordinator.get(e.player().uuid()), false);
    MELDED.remove(e.player().uuid());
    SPARED.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef player) || !MELDED.contains(player.uuid())) {
      return;
    }
    MeldSession session = coordinator.get(player.uuid());
    if (session != null && session.melded) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onAct(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player)) {
      return;
    }
    if (e.entity() instanceof LivingRef victim && e.finalDamage() >= victim.health()
        && masterworked(player)) {
      return;
    }
    if (e.entity() instanceof LivingRef victim && !(victim instanceof PlayerRef)
        && (spared(player.uuid()) || StealthCore.isQuietHit(player.uuid(), victim.uuid()))) {
      return;
    }
    MeldSession session = coordinator.get(player.uuid());
    if (session != null) {
      session.struck = true;
    }
    resetSession(player, true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onHurt(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && e.finalDamage() > 0D) {
      resetSession(player, true);
    }
  }

  @Handle
  public void onInteract(PlayerInteractEvent e) {
    if (spared(e.player().uuid())) {
      return;
    }
    for (Predicate<PlayerInteractEvent> exempt : EXEMPT_INTERACTIONS.values()) {
      if (exempt.test(e)) {
        return;
      }
    }
    resetSession(e.player(), true);
  }

  @Override
  public void onTick() {
    List<PlayerProfile> candidates = learnedCandidates(AdaptApi.clock().millis());
    CandidateBatch batch = candidateBatch(candidates.size(), candidateCursor);
    candidateCursor = batch.nextCursor;
    for (int index = batch.start; index < batch.end; index++) {
      PlayerProfile adaptPlayer = candidates.get(index);
      PlayerRef player = adaptPlayer.player();
      if (player == null) {
        continue;
      }
      AdaptApi.scheduler().runEntity(player, () -> startSessionIfEligible(player, player.isSneaking()));
    }

    for (MeldSession session : coordinator.takeRefreshes(MAX_SESSION_VISITS_PER_TICK)) {
      if (!session.processing.compareAndSet(false, true)) {
        continue;
      }
      if (!AdaptApi.scheduler().runEntity(session.player, () -> evaluateSafely(session))) {
        session.processing.set(false);
        coordinator.remove(session.id, session);
        MELDED.remove(session.id);
      }
    }
  }

  private void evaluateSafely(MeldSession session) {
    try {
      evaluate(session);
    } finally {
      session.processing.set(false);
    }
  }

  private void evaluate(MeldSession session) {
    PlayerRef player = session.player;
    boolean forced = session.forced();
    if (!coordinator.isCurrent(session.id, session) || !player.isOnline()
        || (!forced && (getActiveLevel(player) <= 0 || !player.isSneaking()))) {
      endSession(session, true);
      return;
    }
    if (forced) {
      if (session.melded) {
        applyInvisibility(session);
      } else {
        enterMeld(session, false);
      }
      return;
    }

    StealthCore core = stealth.get();
    core.trackFor(player, this);
    boolean eligible = canRemainEligible(
        player.isSneaking(),
        smokePellet.get().isConcealed(player) || core.isCurrentlyUndetected(player),
        session.melded
    );
    if (!eligible) {
      resetMeld(session, session.melded);
      return;
    }

    long now = AdaptApi.clock().millis();
    if (session.eligibleSince == 0L) {
      session.eligibleSince = now;
    }
    if (!session.melded) {
      long delay = scaledDelay(getMeldDelay(getActiveLevel(player)), delayDivisor(player));
      if (now - session.eligibleSince >= (session.struck ? Nightcloak.delay(this, player, delay) : delay)) {
        enterMeld(session, true);
      }
      return;
    }
    applyInvisibility(session);
  }

  /** {@code sneaking} is the event's state on a sneak press, which fires before the server flips the player's. */
  private void startSessionIfEligible(PlayerRef player, boolean sneaking) {
    UUID playerId = player.uuid();
    if (!player.isOnline() || !sneaking || getActiveLevel(player) <= 0
        || coordinator.contains(playerId)) {
      return;
    }
    coordinator.admit(playerId, new MeldSession(player, playerId));
  }

  private void enterMeld(MeldSession session, boolean reward) {
    PlayerRef player = session.player;
    session.melded = true;
    session.struck = false;
    MELDED.add(session.id);
    HudStatus.toggle(session.id, this, true);
    applyInvisibility(session);
    if (reward) {
      rewardMeld(session, player);
    }
    cue(player.location().add(0, 1.0D, 0), FxCue.of(StealthDeclarations.cue("veil_enter")),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.SMOKE, 1, 0, -0.74D, 0, 0.06D, 0.004D));
  }

  private void rewardMeld(MeldSession session, PlayerRef player) {
    addStat(player, "stealth.shadowmeld.melds", 1);
    // Pays at most once per level-one meld delay, so re-sneaking for fast melds earns no more than slow ones.
    if (meldXp.isReady(session.id, getConfig().meldDelayStartMillis)) {
      meldXp.mark(session.id);
      xp(player, getConfig().xpOnMeld);
    }
  }

  private void resetSession(PlayerRef player, boolean feedback) {
    MeldSession session = coordinator.get(player.uuid());
    if (session != null) {
      AdaptApi.scheduler().runEntity(player, () -> resetMeld(session, feedback));
    }
  }

  private void resetMeld(MeldSession session, boolean feedback) {
    session.eligibleSince = 0L;
    session.forcedUntil = 0L;
    if (!session.melded) {
      return;
    }
    session.melded = false;
    MELDED.remove(session.id);
    HudStatus.clear(session.id, this, HudGlyph.TOGGLE);
    removeInvisibility(session);
    PlayerRef player = session.player;
    if (feedback && player.isOnline()) {
      cue(player.location().add(0, 1.0D, 0), FxCue.of(StealthDeclarations.cue("veil_break")),
          FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.particle(Particles.SMOKE, 2, 0, -0.45D, 0, 0.1D, 0.006D));
    }
  }

  private void applyInvisibility(MeldSession session) {
    if (StealthVeil.veil(session.player)) {
      session.appliedInvisibility = true;
    }
  }

  private void removeInvisibility(MeldSession session) {
    if (!session.appliedInvisibility) {
      return;
    }
    session.appliedInvisibility = false;
    PlayerRef player = session.player;
    if (!player.isOnline() || smokePellet.get().isConcealed(player)) {
      return;
    }
    StealthVeil.unveil(player);
  }

  private void endSession(MeldSession session, boolean feedback) {
    if (session == null || !coordinator.remove(session.id, session)) {
      return;
    }
    resetMeld(session, feedback);
  }

  @Override
  public void unregister() {
    List<MeldSession> sessions = coordinator.clear();
    MELDED.clear();
    SPARED.clear();
    for (MeldSession session : sessions) {
      AdaptApi.scheduler().runEntity(session.player, () -> removeInvisibility(session));
    }
    super.unregister();
  }

  private long getMeldDelay(int level) {
    return computeMeldDelay(
        getConfig().meldDelayStartMillis,
        getConfig().meldDelayEndMillis,
        level,
        getMaxLevel()
    );
  }

  record CandidateBatch(int start, int end, int nextCursor) {
    int size() {
      return end - start;
    }
  }

  private static final class MeldSession {
    private final PlayerRef player;
    private final UUID id;
    private final AtomicBoolean processing = new AtomicBoolean();
    private volatile long eligibleSince;
    private volatile boolean melded;
    private volatile boolean appliedInvisibility;
    /** Whether the player's own attack broke the meld this session last formed. */
    private volatile boolean struck;
    private volatile long forcedUntil;

    private MeldSession(PlayerRef player, UUID id) {
      this.player = player;
      this.id = id;
    }

    private boolean forced() {
      return forcedUntil > AdaptApi.clock().millis();
    }
  }

  @ConfigDescription("Remain sneaking and undetected to become invisible; acting, taking damage, or standing ends the meld.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Delay before melding at level one, in milliseconds.", impact = "Higher values make the first level take longer to become invisible.")
    long meldDelayStartMillis = 3000L;
    @ConfigDoc(value = "Delay before melding at maximum level, in milliseconds.", impact = "Lower values make maximum-level Shadowmeld activate faster.")
    long meldDelayEndMillis = 250L;
    @ConfigDoc(value = "Experience granted the moment you meld into shadow.", impact = "Higher values level the adaptation faster.")
    double xpOnMeld = 6;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      maxLevel = 4;
      initialCost = 3;
    }
  }

  public enum Gesture { AUTOMATIC, DOUBLE }
}
