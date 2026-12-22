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
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.GlowLayers;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.RunsWithoutLearnedAdaptation;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.GlowColor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiPredicate;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.ToDoubleBiFunction;
import java.util.function.ToLongBiFunction;

import java.util.function.Supplier;
public class StealthCore extends SimpleAdaptation<StealthCore.Config> {
  public static final Id ID = Id.adapt("stealth/silent_step");
  static final List<String> DEFAULT_TARGETING_BLACKLIST = List.of("WARDEN", "WITHER", "PHANTOM", "ENDER_DRAGON");
  private static final String AMBIENT_STATUS = "stealth-silent-step";
  private static final String BACKSTAB_LEDGER = "stealth:backstab";
  public static final PlayerPreference<CommonPreferences.Toggle> GLOWS = CommonPreferences.toggle("glows", Text.key("adapt.stealthcore.preferences.preference_glows"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> STATUS = CommonPreferences.toggle("status", Text.key("adapt.stealthcore.preferences.preference_status"), CommonPreferences.Toggle.OFF);

  static final int HARD_MAX_ACTIVE_SESSIONS = 2_048;
  static final int HARD_MAX_OWNER_REFRESH_DISPATCHES_PER_TICK = 128;
  static final int HARD_MAX_SCAN_DISPATCHES_PER_TICK = 16;
  static final int HARD_MAX_SCAN_COMPLETIONS_PER_TICK = 16;
  static final int HARD_MAX_SCAN_AUDITS_PER_TICK = 64;
  static final int HARD_MAX_ACTIVE_SCANS = 128;
  static final int HARD_MAX_CANDIDATES_PER_SCAN = 32;
  static final int HARD_MAX_CANDIDATE_HANDOFFS_PER_WINDOW = 512;
  static final int HARD_MAX_GLOW_OPERATIONS_PER_WINDOW = 128;
  static final int HARD_MAX_GLOW_HANDOFFS_PER_TICK = 128;
  static final int HARD_MAX_PENDING_GLOW_OPERATIONS = 131_072;
  static final double HARD_MAX_STEALTH_RADIUS = 16D;
  static final double HARD_MAX_DETECTION_RADIUS = 24D;
  static final long WORK_WINDOW_NANOS = 50_000_000L;
  private static final int HARD_MIN_DIM_DURATION_TICKS = 160;
  private static final long MIN_THREAT_SCAN_INTERVAL_MILLIS = 200L;
  private static final long MAX_THREAT_SCAN_INTERVAL_MILLIS = 5_000L;
  private static final int HARD_MAX_SCAN_COMPLETION_DELAY_TICKS = 4;
  private static final String SLOT_FALL = "fall";
  private static final int HARD_MAX_PROVOKED_MOBS = 4_096;
  private static final double LINE_OF_SIGHT_RANGE = 128D;
  private static final Id DARKNESS = Id.minecraft("darkness");
  private static final String THREAT_CHANNEL = "stealth/threat";
  private static final int THREAT_MARK_TICKS = 30;
  private static final float VIGNETTE_STRENGTH = 0.22F;
  private static final int VIGNETTE_FADE_IN_TICKS = 10;
  private static final int VIGNETTE_FADE_OUT_TICKS = 12;
  private static final int MAX_DETECTION_SOURCES = 8;
  private static final double AWARE_CEILING = 0.9D;
  private static final int HARD_MAX_TRACKED = 4_096;
  private static final int HARD_MAX_PER_PLAYER = 64;
  private static final long UNSEEN_KILL_MILLIS = 1_000L;
  private static final long UNSEEN_SHOT_MILLIS = 10_000L;
  private static final long SEEN_MARK_MILLIS = 5_000L;
  private static final long SIGHT_GAP_MILLIS = 1_000L;
  private static final long LOSE_TARGET_SWEEP_MILLIS = 250L;
  private static final Map<Id, ConcealRule> CONCEAL_RULES = new ConcurrentHashMap<>();
  private static final Map<Id, ToDoubleBiFunction<PlayerRef, MobRef>> DETECTION_SCALES = new ConcurrentHashMap<>();
  private static final List<BiPredicate<PlayerRef, LivingRef>> BLIND_RULES = new CopyOnWriteArrayList<>();
  private static final Map<Id, BiPredicate<PlayerRef, LivingRef>> SEEN_RULES = new ConcurrentHashMap<>();
  private static final Map<Id, ToLongBiFunction<PlayerRef, LivingRef>> DETECT_GRACES = new ConcurrentHashMap<>();
  private static final Map<Id, SpottedHandler> SPOTTED_HANDLERS = new ConcurrentHashMap<>();
  private static final Map<UUID, Map<UUID, Long>> QUIET_HITS = new ConcurrentHashMap<>();
  private static final Map<UUID, Shot> UNSEEN_SHOTS = new ConcurrentHashMap<>();
  private static final Map<UUID, Long> UNDETECTED = new ConcurrentHashMap<>();
  private static final Map<UUID, UnseenHit> UNSEEN_HITS = new ConcurrentHashMap<>();
  private static final Map<UUID, Long> REVEALED_AT = new ConcurrentHashMap<>();
  private final Map<UUID, Long> unseenNext = new ConcurrentHashMap<>();
  private final Map<UUID, Map<UUID, Long>> seenMarks = new ConcurrentHashMap<>();
  private final Set<UUID> sneakRule = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Map<UUID, Sight>> sightings = new ConcurrentHashMap<>();
  private final Map<UUID, Map<UUID, Spot>> spotted = new ConcurrentHashMap<>();
  private final Map<UUID, LoseWatch> loseWatches = new ConcurrentHashMap<>();
  private final Map<UUID, DimState> dimmed = new ConcurrentHashMap<>();
  private final Map<UUID, List<Long>> recentBackstabs = new ConcurrentHashMap<>();
  /** Mob uuid to the last player who hurt it, so the mob may keep fighting back. */
  private final Map<UUID, Provocation> provoked = new ConcurrentHashMap<>();
  private final Map<UUID, Map<UUID, ThreatGlow>> threatGlows = new ConcurrentHashMap<>();
  private final StealthSessionCoordinator<SneakSession> coordinator =
      new StealthSessionCoordinator<>(HARD_MAX_ACTIVE_SESSIONS);
  private final StealthCapacityGate scanCapacity = new StealthCapacityGate(HARD_MAX_ACTIVE_SCANS);
  private final StealthWindowBudget workBudget = new StealthWindowBudget(
      HARD_MAX_SCAN_DISPATCHES_PER_TICK,
      HARD_MAX_CANDIDATE_HANDOFFS_PER_WINDOW,
      HARD_MAX_GLOW_OPERATIONS_PER_WINDOW,
      WORK_WINDOW_NANOS
  );
  private final ConcurrentLinkedQueue<ThreatScan> scanAuditQueue = new ConcurrentLinkedQueue<>();
  private final ConcurrentLinkedQueue<ThreatScan> completedScans = new ConcurrentLinkedQueue<>();
  private final StealthCoalescingQueue<GlowOperation> glowQueue =
      new StealthCoalescingQueue<>(HARD_MAX_PENDING_GLOW_OPERATIONS);
  private final Cooldowns redThreatCooldown = cooldowns();
  private final Supplier<StealthShadowDecoy> shadowDecoy;
  private final Supplier<StealthSmokePellet> smokePellet;
  private volatile Set<Id> blacklistCache;
  private volatile List<String> blacklistSource;

  public static StealthCore of(Skill<?> skill) {
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof StealthCore found) {
        return found;
      }
    }
    return null;
  }

  public StealthCore(Supplier<StealthShadowDecoy> shadowDecoy, Supplier<StealthSmokePellet> smokePellet) {
    super(ID);
    needs(PlatformNeed.attribute(Attributes.SAFE_FALL_DISTANCE));
    this.shadowDecoy = Objects.requireNonNull(shadowDecoy);
    this.smokePellet = Objects.requireNonNull(smokePellet);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("white_wool"));
    setInterval(50);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_sword"))
        .key("challenge_stealth_silent_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("diamond_sword"))
        .key("challenge_stealth_silent_5in10")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_stealth_silent_200", "stealth.silent-step.backstabs", 200, 400);
  }

  /** Every Stealth mutation keeps concealment at its top level, the floor Umbral Form builds on. */
  @Override
  public int getKeptLevel() {
    return getMaxLevel();
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, GLOWS, STATUS);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    PlayerRef p = player.player();
    stopSession(p, true);
    if (isPlayerEnabled(p) && p.isSneaking()) {
      startSession(p, null);
    }
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getStealthRadius(level) - getStealthRadius(1), 1), 1);
    statLore(v, Format.pc(getMobBackstabMultiplier(level) - 1D, 0), 2);
    statLore(v, Format.pc(getPlayerBackstabMultiplier(level) - 1D, 0), 3);
    statLore(v, Format.f(getSafeFallBlocks(level), 0), 4);
  }

  /** A creature or player the skill pays kill rewards for: not an armor stand, a farmed mob, a minion or a grave mob. */
  private boolean paysBackstab(PlayerRef attacker, LivingRef target) {
    return (target instanceof MobRef || target instanceof PlayerRef)
        && MobOrigin.paysKillReward(getSkill(), attacker, target);
  }

  public boolean isUndetected(PlayerRef player, LivingRef observer) {
    return player != null && observer != null && getActiveLevel(player) > 0 && unseenBy(player, observer);
  }

  /**
   * Whether {@code observer} cannot detect {@code player} right now, by this skill's detection rules and every rule
   * pair abilities added: {@link #blindTo}, {@link StealthUnseen} marks, {@link #undetected} windows,
   * {@link #markUnseen}, {@link #markSeen}, {@link #contributeSeen}, {@link #concealment}, {@link #sneakDetection},
   * {@link #contributeDetection}, {@link #detectGrace} and {@link #onSpotted}.
   */
  public boolean unseenBy(PlayerRef player, LivingRef observer) {
    return judgeUnseen(player, observer, true);
  }

  /** {@link #unseenBy} without the {@link #blindTo} rules, for Death Mark's judgement. */
  public boolean unseenByDetection(PlayerRef player, LivingRef observer) {
    return judgeUnseen(player, observer, false);
  }

  private boolean judgeUnseen(PlayerRef player, LivingRef observer, boolean blindRules) {
    if (player == null || observer == null || player.uuid().equals(observer.uuid())) {
      return false;
    }
    if (observer instanceof PlayerRef viewer && viewer.gameMode() == GameMode.SPECTATOR) {
      return true;
    }
    if (seenMarked(player.uuid(), observer.uuid())) {
      return false;
    }
    if (blindRules && blind(player, observer)) {
      return true;
    }
    boolean blacklisted = isTargetBlacklistType(observer.type());
    if (observer instanceof MobRef mob && !blacklisted
        && (StealthUnseen.marked(mob, player) || live(UNDETECTED, player.uuid()))) {
      return true;
    }
    if (live(unseenNext, player.uuid())) {
      return true;
    }
    if (contributedSeen(player, observer)) {
      return false;
    }
    if (isForcedConcealed(player) && !blacklisted) {
      return true;
    }
    if (!stanceHides(player, blacklisted ? null : concealFor(player, observer))) {
      return false;
    }
    if (observer instanceof MobRef
        && !getConfig().allMobsAffectStealthVisibility
        && !blacklisted) {
      return true;
    }
    if (observer instanceof MobRef mob && !blacklisted && outsideScaledRange(player, mob)) {
      return true;
    }
    ThreatLevel level = threat(player, observer);
    return level != ThreatLevel.CAN_DETECT || (observer instanceof MobRef mob && keptUnseen(player, mob));
  }

  /** The scan's NONE, ALMOST_DETECT or CAN_DETECT for one observer now, after any {@link #detectGrace}. */
  public ThreatLevel threat(PlayerRef player, LivingRef observer) {
    if (player == null || observer == null) {
      return ThreatLevel.NONE;
    }
    return graced(player, observer, getThreatLevel(observer, player.eyeLocation(), getDetectionLookDotThreshold(),
        getAlmostLookDotMargin()));
  }

  /** Whether {@code observer} sees the player but its {@link #detectGrace} has not run out. */
  public boolean almostDetecting(PlayerRef player, LivingRef observer) {
    return threat(player, observer) == ThreatLevel.ALMOST_DETECT;
  }

  /** Silent Step's mob backstab multiplier at the player's level; 1 without Silent Step. */
  public double backstabMultiplier(PlayerRef player) {
    int level = player == null ? 0 : getActiveLevel(player);
    return level <= 0 ? 1D : getMobBackstabMultiplier(level);
  }

  /** Hits by {@code player} on {@code target} within {@code ticks} provoke nothing, alert no group and break no meld. */
  public static void quietHit(PlayerRef player, UUID target, int ticks) {
    if (player == null || target == null || ticks <= 0) {
      return;
    }
    long now = AdaptApi.clock().millis();
    if (QUIET_HITS.size() >= HARD_MAX_TRACKED && !QUIET_HITS.containsKey(player.uuid())) {
      return;
    }
    Map<UUID, Long> targets = QUIET_HITS.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    if (targets.size() >= HARD_MAX_PER_PLAYER) {
      targets.values().removeIf((Long until) -> until <= now);
    }
    if (targets.size() < HARD_MAX_PER_PLAYER || targets.containsKey(target)) {
      targets.merge(target, now + (ticks * 50L), Math::max);
    }
  }

  /** Whether a {@link #quietHit} window from {@code player} on {@code target} is open. */
  public static boolean isQuietHit(UUID player, UUID target) {
    Map<UUID, Long> targets = player == null ? null : QUIET_HITS.get(player);
    Long until = targets == null || target == null ? null : targets.get(target);
    return until != null && until > AdaptApi.clock().millis();
  }

  private static boolean anyQuietHit(UUID player) {
    Map<UUID, Long> targets = QUIET_HITS.get(player);
    if (targets == null) {
      return false;
    }
    long now = AdaptApi.clock().millis();
    for (Long until : targets.values()) {
      if (until > now) {
        return true;
      }
    }
    return false;
  }

  /**
   * While {@code rule} answers for a player, upright or sprinting stances count as sneaking, the Silent Step scan
   * shrinks by its range scale, observers inside its notice range still see, and a mobs-only rule never hides from
   * players. Blacklisted types ignore it.
   */
  public static Subscription concealment(Id source, ConcealRule rule) {
    CONCEAL_RULES.put(source, rule);
    return () -> CONCEAL_RULES.remove(source, rule);
  }

  private @Nullable Conceal concealFor(PlayerRef player, LivingRef observer) {
    if (CONCEAL_RULES.isEmpty()) {
      return null;
    }
    boolean upright = false;
    boolean sprinting = false;
    boolean found = false;
    double distance = distance(player, observer);
    for (ConcealRule rule : CONCEAL_RULES.values()) {
      Conceal conceal = rule.of(player);
      if (conceal == null || (conceal.mobsOnly() && observer instanceof PlayerRef) || distance <= conceal.noticeRange()) {
        continue;
      }
      found = true;
      upright |= conceal.upright();
      sprinting |= conceal.sprinting();
    }
    return found ? new Conceal(upright, sprinting, 1D, 0D, false) : null;
  }

  private double concealScale(PlayerRef player, boolean players) {
    double scale = 1D;
    for (ConcealRule rule : CONCEAL_RULES.values()) {
      Conceal conceal = rule.of(player);
      if (conceal != null && !(players && conceal.mobsOnly()) && Double.isFinite(conceal.rangeScale())) {
        scale = Math.min(scale, Math.max(0D, conceal.rangeScale()));
      }
    }
    return scale;
  }

  private boolean stanceHides(PlayerRef player, @Nullable Conceal conceal) {
    if (player.isSneaking() || sneakRule.contains(player.uuid())) {
      return true;
    }
    return conceal != null && (conceal.sprinting() || (conceal.upright() && !player.isSprinting()));
  }

  /** Scales how far a mob notices the player, multiplied over every contributor; replaces {@code source}'s last one. */
  public static Subscription contributeDetection(Id source, ToDoubleBiFunction<PlayerRef, MobRef> rangeScale) {
    DETECTION_SCALES.put(source, rangeScale);
    return () -> DETECTION_SCALES.remove(source, rangeScale);
  }

  private static double detectionScale(PlayerRef player, MobRef mob) {
    double scale = 1D;
    for (ToDoubleBiFunction<PlayerRef, MobRef> contributor : DETECTION_SCALES.values()) {
      double value = contributor.applyAsDouble(player, mob);
      if (Double.isFinite(value)) {
        scale *= Math.max(0D, value);
      }
    }
    return scale;
  }

  private boolean outsideScaledRange(PlayerRef player, MobRef mob) {
    if (DETECTION_SCALES.isEmpty()) {
      return false;
    }
    double scale = detectionScale(player, mob);
    return scale < 1D && distance(player, mob) > getStealthRadius(getActiveLevel(player)) * scale;
  }

  /** For {@code ticks} no non-blacklisted mob sees the player, whatever their stance; mobs hunting them now let go. */
  public static void undetected(PlayerRef player, int ticks) {
    if (player == null || ticks <= 0) {
      return;
    }
    prune(UNDETECTED);
    UNDETECTED.merge(player.uuid(), AdaptApi.clock().millis() + (ticks * 50L), Math::max);
    StealthSmoke.shakeOff(player, HARD_MAX_STEALTH_RADIUS);
  }

  /** A true answer means {@code observer} cannot detect the player, for every check but Death Mark's. */
  public static Subscription blindTo(BiPredicate<PlayerRef, LivingRef> blind) {
    BLIND_RULES.add(blind);
    return () -> BLIND_RULES.remove(blind);
  }

  private static boolean blind(PlayerRef player, LivingRef observer) {
    for (BiPredicate<PlayerRef, LivingRef> rule : BLIND_RULES) {
      if (rule.test(player, observer)) {
        return true;
      }
    }
    return false;
  }

  /** An extra seen test: while it answers true the observer sees the player; replaces {@code source}'s last one. */
  public static Subscription contributeSeen(Id source, BiPredicate<PlayerRef, LivingRef> sees) {
    SEEN_RULES.put(source, sees);
    return () -> SEEN_RULES.remove(source, sees);
  }

  private static boolean contributedSeen(PlayerRef player, LivingRef observer) {
    for (BiPredicate<PlayerRef, LivingRef> rule : SEEN_RULES.values()) {
      if (rule.test(player, observer)) {
        return true;
      }
    }
    return false;
  }

  /** An observer must see the player for the longest grace of unbroken sight before it detects; it almost detects meanwhile. */
  public static Subscription detectGrace(Id source, ToLongBiFunction<PlayerRef, LivingRef> graceMillis) {
    DETECT_GRACES.put(source, graceMillis);
    return () -> DETECT_GRACES.remove(source, graceMillis);
  }

  private ThreatLevel graced(PlayerRef player, LivingRef observer, ThreatLevel raw) {
    if (DETECT_GRACES.isEmpty()) {
      return raw;
    }
    long grace = 0L;
    for (ToLongBiFunction<PlayerRef, LivingRef> rule : DETECT_GRACES.values()) {
      grace = Math.max(grace, rule.applyAsLong(player, observer));
    }
    Map<UUID, Sight> sights = sightings.get(player.uuid());
    if (raw != ThreatLevel.CAN_DETECT || grace <= 0L) {
      if (sights != null) {
        sights.remove(observer.uuid());
      }
      return raw;
    }
    long now = AdaptApi.clock().millis();
    if (sights == null) {
      sights = sightings.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    }
    Sight sight = sights.get(observer.uuid());
    if (sight == null || now - sight.last() > SIGHT_GAP_MILLIS) {
      if (sights.size() >= HARD_MAX_PER_PLAYER && sight == null) {
        return raw;
      }
      sight = new Sight(now, now);
    }
    sights.put(observer.uuid(), new Sight(sight.first(), now));
    return now - sight.first() >= grace ? ThreatLevel.CAN_DETECT : ThreatLevel.ALMOST_DETECT;
  }

  /** Called when a mob first sees an unseen player; a true answer keeps the player unseen by it. */
  public static Subscription onSpotted(Id source, SpottedHandler handler) {
    SPOTTED_HANDLERS.put(source, handler);
    return () -> SPOTTED_HANDLERS.remove(source, handler);
  }

  private boolean keptUnseen(PlayerRef player, MobRef mob) {
    if (SPOTTED_HANDLERS.isEmpty()) {
      return false;
    }
    long now = AdaptApi.clock().millis();
    Map<UUID, Spot> spots = spotted.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    Spot spot = spots.get(mob.uuid());
    if (spot != null && now - spot.at() <= SIGHT_GAP_MILLIS) {
      spots.put(mob.uuid(), new Spot(spot.kept(), now));
      return spot.kept();
    }
    boolean kept = false;
    for (SpottedHandler handler : SPOTTED_HANDLERS.values()) {
      if (handler.spotted(player, mob)) {
        kept = true;
        break;
      }
    }
    if (spots.size() >= HARD_MAX_PER_PLAYER) {
      spots.values().removeIf((Spot old) -> now - old.at() > SIGHT_GAP_MILLIS);
    }
    if (spots.size() < HARD_MAX_PER_PLAYER) {
      spots.put(mob.uuid(), new Spot(kept, now));
    }
    return kept;
  }

  /** Stamps {@code arrow} as shot unseen by {@code shooter}, for Silent Step's backstab and {@code DeathMark.strike}. */
  public static void markUnseenShot(ProjectileRef arrow, PlayerRef shooter) {
    if (arrow == null || shooter == null) {
      return;
    }
    if (UNSEEN_SHOTS.size() >= HARD_MAX_TRACKED) {
      long now = AdaptApi.clock().millis();
      UNSEEN_SHOTS.values().removeIf((Shot shot) -> shot.until() <= now);
      if (UNSEEN_SHOTS.size() >= HARD_MAX_TRACKED) {
        return;
      }
    }
    UNSEEN_SHOTS.put(arrow.uuid(), new Shot(shooter.uuid(), AdaptApi.clock().millis() + UNSEEN_SHOT_MILLIS));
  }

  public static boolean unseenShot(ProjectileRef arrow) {
    Shot shot = arrow == null ? null : UNSEEN_SHOTS.get(arrow.uuid());
    if (shot == null || shot.until() <= AdaptApi.clock().millis()) {
      return false;
    }
    EntityRef shooter = arrow.shooter();
    return shooter != null && shooter.uuid().equals(shot.shooter());
  }

  /** The player whose last hit on {@code victim} within a second was unseen; never a pet's or golem's kill. */
  public static @Nullable PlayerRef unseenKiller(LivingRef victim) {
    UnseenHit hit = victim == null ? null : UNSEEN_HITS.get(victim.uuid());
    if (hit != null && AdaptApi.clock().millis() - hit.at() <= UNSEEN_KILL_MILLIS && hit.player().isOnline()) {
      return hit.player();
    }
    UUID executor = StealthExecution.executedBy(victim);
    PlayerRef player = executor == null ? null : AdaptApi.platform().host().player(executor);
    return player != null && player.isOnline() ? player : null;
  }

  /**
   * Counts {@code player}'s hit on {@code victim}, dispatched as {@code dispatchId}, as unseen for {@link #unseenKiller},
   * as an opening does.
   */
  public static void creditUnseenHit(PlayerRef player, LivingRef victim, long dispatchId) {
    if (player == null || victim == null) {
      return;
    }
    if (UNSEEN_HITS.size() >= HARD_MAX_TRACKED) {
      long now = AdaptApi.clock().millis();
      UNSEEN_HITS.values().removeIf((UnseenHit old) -> now - old.at() > UNSEEN_KILL_MILLIS);
      if (UNSEEN_HITS.size() >= HARD_MAX_TRACKED) {
        return;
      }
    }
    UNSEEN_HITS.put(victim.uuid(), new UnseenHit(player, AdaptApi.clock().millis(), dispatchId));
  }

  /** Millis when the player last went from undetected to detected; 0 if never. */
  public static long revealedAt(UUID player) {
    Long at = player == null ? null : REVEALED_AT.get(player);
    return at == null ? 0L : at;
  }

  /**
   * Mobs hunting the player drop them once they have been out of its sight for {@code outOfSightMillis}. The watch
   * lasts a while past the last call, at least two sweeps beyond the window, so callers refresh it while it applies.
   */
  public void loseTarget(PlayerRef player, long outOfSightMillis) {
    if (player == null || outOfSightMillis <= 0L) {
      return;
    }
    long now = AdaptApi.clock().millis();
    LoseWatch watch = loseWatches.get(player.uuid());
    if (watch == null || watch.millis != outOfSightMillis) {
      watch = new LoseWatch(player, outOfSightMillis, now);
      loseWatches.put(player.uuid(), watch);
    }
    watch.until = now + outOfSightMillis + Math.max(outOfSightMillis, LOSE_TARGET_SWEEP_MILLIS * 2L);
  }

  private void sweepLoseTargets(long now) {
    for (LoseWatch watch : loseWatches.values()) {
      if (watch.until <= now || !watch.player.isOnline()) {
        loseWatches.remove(watch.player.uuid(), watch);
        continue;
      }
      if (now < watch.nextSweepAt) {
        continue;
      }
      watch.nextSweepAt = now + LOSE_TARGET_SWEEP_MILLIS;
      AdaptApi.scheduler().runEntity(watch.player, () -> sweepLoseTargetsOwned(watch, AdaptApi.clock().millis()));
    }
  }

  private void sweepLoseTargetsOwned(LoseWatch watch, long now) {
    PlayerRef player = watch.player;
    Loc eye = player.eyeLocation();
    Set<UUID> hunting = new HashSet<>();
    for (EntityRef entity : nearbyEntities(player.location(), HARD_MAX_DETECTION_RADIUS, (EntityRef candidate) ->
        candidate instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid()))) {
      MobRef mob = (MobRef) entity;
      if (isTargetBlacklistType(mob.type())) {
        continue;
      }
      hunting.add(mob.uuid());
      if (hasLineOfSight(mob, eye)) {
        watch.lastSeen.put(mob.uuid(), now);
        continue;
      }
      long seen = watch.lastSeen.getOrDefault(mob.uuid(), watch.startedAt);
      if (now - seen >= watch.millis) {
        watch.lastSeen.remove(mob.uuid());
        LoseTarget.drop(mob);
      }
    }
    watch.lastSeen.keySet().retainAll(hunting);
  }

  /** The player's first hit within {@code millis} counts as an ambush: unseen for every Stealth check. */
  public void markAmbush(PlayerRef player, long millis) {
    markUnseen(player, millis);
  }

  /** Until the player's next hit, within {@code millis}, every observer counts as not seeing them. */
  public void markUnseen(PlayerRef player, long millis) {
    if (player != null && millis > 0L) {
      unseenNext.merge(player.uuid(), AdaptApi.clock().millis() + millis, Math::max);
    }
  }

  /** {@code observer} counts as seeing the player for a few seconds, whatever conceals them. */
  public void markSeen(PlayerRef player, LivingRef observer) {
    if (player == null || observer == null) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Map<UUID, Long> observers = seenMarks.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    if (observers.size() >= HARD_MAX_PER_PLAYER) {
      observers.values().removeIf((Long until) -> until <= now);
    }
    if (observers.size() < HARD_MAX_PER_PLAYER || observers.containsKey(observer.uuid())) {
      observers.put(observer.uuid(), now + SEEN_MARK_MILLIS);
    }
  }

  private boolean seenMarked(UUID player, UUID observer) {
    Map<UUID, Long> observers = seenMarks.get(player);
    Long until = observers == null ? null : observers.get(observer);
    return until != null && until > AdaptApi.clock().millis();
  }

  /** While on, mobs judge the player by the sneak rule whatever their stance. */
  public void sneakDetection(UUID player, boolean on) {
    if (player == null) {
      return;
    }
    if (on) {
      sneakRule.add(player);
    } else {
      sneakRule.remove(player);
    }
  }

  private static double distance(EntityRef a, EntityRef b) {
    Loc from = a.location();
    Loc to = b.location();
    return from.sameWorld(to) ? from.position().subtract(to.position()).length() : Double.MAX_VALUE;
  }

  private static boolean live(Map<UUID, Long> windows, UUID player) {
    Long until = windows.get(player);
    if (until == null) {
      return false;
    }
    if (until > AdaptApi.clock().millis()) {
      return true;
    }
    windows.remove(player, until);
    return false;
  }

  private static void prune(Map<UUID, Long> windows) {
    if (windows.size() >= HARD_MAX_TRACKED) {
      long now = AdaptApi.clock().millis();
      windows.values().removeIf((Long until) -> until <= now);
    }
  }

  /**
   * Whether the sneaking player's last complete scan found no one who sees them. Silent Step learners are tracked on
   * their own; anyone else only while a consumer has asked for it through {@link #trackFor}.
   */
  public boolean isCurrentlyUndetected(PlayerRef player) {
    if (player != null && live(UNDETECTED, player.uuid())) {
      return true;
    }
    if (player == null || !player.isSneaking()) {
      return false;
    }
    SneakSession session = coordinator.get(player.uuid());
    return session != null && cachedUndetected(
        isForcedConcealed(player),
        session.active.get(),
        coordinator.isCurrent(session.playerId, session),
        session.threatStateKnown,
        session.detected
    );
  }

  /**
   * Keeps detection tracked for {@code player} while {@code consumer} stays active for them, so
   * {@link #isCurrentlyUndetected} answers without Silent Step. A session opened this way gives none of Silent Step's
   * effects: no target drops, softened falls, dimming, threat marks or detection HUD.
   */
  public void trackFor(PlayerRef player, Adaptation<?> consumer) {
    if (player != null && consumer != null && consumer.getActiveLevel(player) > 0) {
      startSession(player, consumer);
    }
  }

  /** Invisibility counts as undetected at once; otherwise a complete scan must have found no one who sees. */
  static boolean cachedUndetected(boolean concealed, boolean active, boolean current, boolean known,
                                  boolean detected) {
    return active && current && (concealed || (known && !detected));
  }

  /** Whether a finished scan marks the player detected: never while hidden, however squarely they are looked at. */
  static boolean detectedAfterScan(boolean concealed, boolean completeSnapshot, boolean canDetect) {
    return !concealed && (!completeSnapshot || canDetect);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    stopSession(player, true);
    recentBackstabs.remove(id);
    redThreatCooldown.clear(id);
    forgetPlayer(id);
  }

  private void forgetPlayer(UUID id) {
    unseenNext.remove(id);
    seenMarks.remove(id);
    sneakRule.remove(id);
    sightings.remove(id);
    spotted.remove(id);
    loseWatches.remove(id);
    QUIET_HITS.remove(id);
    UNDETECTED.remove(id);
    REVEALED_AT.remove(id);
    StealthUnseen.forget(id);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef p = e.player();
    if (e.isSneaking() || isForcedConcealed(p)) {
      startSession(p, null);
      return;
    }

    stopSession(p);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef p)) {
      return;
    }

    if (e.entity() instanceof MobRef marked && StealthUnseen.marked(marked, p)) {
      e.setCancelled(true);
      if (marked.target() != null && marked.target().uuid().equals(p.uuid())) {
        LoseTarget.dropOwned(marked);
      }
      return;
    }

    if (isTargetBlacklistType(e.entity().type())) {
      return;
    }

    boolean forcedConcealment = isForcedConcealed(p);
    SneakSession session = coordinator.get(p.uuid());
    if ((session == null && !forcedConcealment) || getActiveLevel(p) <= 0) {
      return;
    }

    if (retaliates(e, p) || (session != null && !forcedConcealment && session.threatStateKnown && session.detected)) {
      return;
    }

    e.setCancelled(true);
    if (e.entity() instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(p.uuid())) {
      LoseTarget.dropOwned(mob);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void provoke(EntityDamageByEntityEvent e) {
    if (!(e.causingEntity() instanceof PlayerRef attacker) || !(e.entity() instanceof MobRef mob)
        || getActiveLevel(attacker) <= 0 || isQuietHit(attacker.uuid(), mob.uuid())) {
      return;
    }
    long now = AdaptApi.clock().millis();
    if (provoked.size() >= HARD_MAX_PROVOKED_MOBS) {
      provoked.values().removeIf((Provocation provocation) -> provocation.until() <= now);
    }
    if (provoked.size() < HARD_MAX_PROVOKED_MOBS || provoked.containsKey(mob.uuid())) {
      provoked.put(mob.uuid(), new Provocation(attacker.uuid(), now + getConfig().retaliationMemoryMillis));
    }
  }

  /**
   * Remembers unseen hits for {@link #unseenKiller} and spends a {@link #markUnseen} window on the first hit. Any other
   * hit, a pet's or golem's included, becomes the last hit and drops the credit, unless an earlier handler credited
   * this same hit.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void remember(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof LivingRef victim)) {
      return;
    }
    PlayerRef attacker = striker(e);
    boolean unseen = attacker != null && (unseenBy(attacker, victim)
        || (e.damager() instanceof ProjectileRef arrow && unseenShot(arrow)));
    if (unseen) {
      creditUnseenHit(attacker, victim, e.dispatchId());
    } else {
      UnseenHit last = UNSEEN_HITS.get(victim.uuid());
      if (last != null && last.dispatch() != e.dispatchId()) {
        UNSEEN_HITS.remove(victim.uuid(), last);
      }
    }
    if (attacker != null) {
      unseenNext.remove(attacker.uuid());
    }
  }

  /** The player who struck in person or by their own projectile; pets and golems never count. */
  private static @Nullable PlayerRef striker(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player) {
      return player;
    }
    return e.damager() instanceof ProjectileRef arrow && arrow.shooter() instanceof PlayerRef shooter ? shooter : null;
  }

  /**
   * A mob turning on the player because it, or one beside it, was hurt; Silent Step never calls that off. Masterworked,
   * only the victim itself turns.
   */
  private boolean retaliates(EntityTargetEvent e, PlayerRef player) {
    EntityTargetEvent.Reason reason = e.reason();
    if (isQuietHit(player.uuid(), e.entity().uuid())
        || (reason == EntityTargetEvent.Reason.TARGET_ATTACKED_NEARBY_ENTITY && anyQuietHit(player.uuid()))) {
      return false;
    }
    return reason == EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY
        || (reason == EntityTargetEvent.Reason.TARGET_ATTACKED_NEARBY_ENTITY && !masterworked(player))
        || provokedBy(e.entity().uuid(), player.uuid());
  }

  private boolean provokedBy(UUID mob, UUID player) {
    Provocation provocation = provoked.get(mob);
    return provocation != null && provocation.player().equals(player)
        && provocation.until() > AdaptApi.clock().millis();
  }

  @Handle(priority = EventPriority.MONITOR)
  @RunsWithoutLearnedAdaptation
  public void on(PlayerMoveEvent e) {
    if (e.to() == null) {
      return;
    }

    PlayerRef p = e.player();
    UUID playerId = p.uuid();
    if (coordinator.contains(playerId)) {
      return;
    }

    if (!p.isSneaking() && !isForcedConcealed(p)) {
      clearResidualConcealment(p, playerId);
      return;
    }

    if (getActiveLevel(p) <= 0) {
      clearResidualConcealment(p, playerId);
      return;
    }

    startSession(p, null);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    PlayerRef attacker;
    LivingRef target;
    int level;
    if (combat != null) {
      attacker = combat.attacker();
      target = combat.target();
      level = combat.level();
      if (target.uuid().equals(attacker.uuid()) || !isUndetected(attacker, target)) {
        return;
      }
    } else if (e.damager() instanceof ProjectileRef arrow && unseenShot(arrow)
        && arrow.shooter() instanceof PlayerRef shooter && e.entity() instanceof LivingRef struck
        && !struck.uuid().equals(shooter.uuid()) && getActiveLevel(shooter) > 0) {
      attacker = shooter;
      target = struck;
      level = getActiveLevel(shooter);
    } else {
      return;
    }

    double multiplier = (target instanceof PlayerRef) ? getPlayerBackstabMultiplier(level) : getMobBackstabMultiplier(level);
    e.setDamage(e.damage() * multiplier);
    if (paysBackstab(attacker, target)) {
      double credited = CombatXp.claim(BACKSTAB_LEDGER, attacker, target.uuid(),
          CombatXp.effectiveDamage(e.damage(), target.health()), target.maxHealth());
      if (credited > 0D) {
        xp(attacker, credited * getConfig().xpPerBonusDamage);
      }
      addStat(attacker, "stealth.silent-step.backstabs", 1);
    }

    Loc hit = target.location().add(0, 1.0D, 0);
    cue(hit, FxCue.of(StealthDeclarations.cue("backstab")), FxPriority.COMBAT, FxKind.AESTHETIC, attacker,
        (FxEmitter impact) -> impact.burst(Particles.CRIT, 2, 0.07D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.34F, 0.88F));

    long now = AdaptApi.clock().millis();
    UUID uid = attacker.uuid();
    List<Long> backstabs = recentBackstabs.computeIfAbsent(uid, k -> new ArrayList<>());
    backstabs.add(now);
    backstabs.removeIf(timestamp -> now - timestamp > 10000);
    if (backstabs.size() >= 5
        && AdaptApi.settings().advancements()
        && !getPlayer(attacker).isGranted(getId(), "challenge_stealth_silent_5in10")) {
      getPlayer(attacker).grant(getId(), "challenge_stealth_silent_5in10");
    }
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    auditScans(now);
    dispatchGlowOperations();
    dispatchScanCompletions();
    dispatchOwnerRefreshes(now);
    dispatchScans(now);
    sweepLoseTargets(now);
  }

  @Override
  public void unregister() {
    List<SneakSession> sessions = coordinator.clear();
    for (SneakSession session : sessions) {
      session.active.set(false);
      retireScan(session.pendingScan);
      redThreatCooldown.clear(session.playerId);
      PlayerRef owner = session.owner;
      DimState dimState = dimmed.remove(session.playerId);
      Map<UUID, ThreatGlow> activeGlows = threatGlows.remove(session.playerId);
      AdaptApi.scheduler().runEntity(owner, () -> {
        clearDimmingOwned(owner, dimState);
        clearThreatGlowsImmediate(owner, activeGlows);
      });
    }
    scanAuditQueue.clear();
    completedScans.clear();
    scanCapacity.reset();
    glowQueue.clear();
    dimmed.clear();
    threatGlows.clear();
    recentBackstabs.clear();
    provoked.clear();
    unseenNext.clear();
    seenMarks.clear();
    sneakRule.clear();
    sightings.clear();
    spotted.clear();
    loseWatches.clear();
    QUIET_HITS.clear();
    UNSEEN_SHOTS.clear();
    UNDETECTED.clear();
    UNSEEN_HITS.clear();
    REVEALED_AT.clear();
    StealthUnseen.clear();
    StealthExecution.clear();
    glow().clearLayer(GlowLayers.STEALTH_THREAT);
    super.unregister();
  }

  /** Opens a session for a Silent Step learner, or a tracking-only one when {@code consumer} asks for it. */
  private void startSession(PlayerRef player, Adaptation<?> consumer) {
    UUID playerId = player.uuid();
    SneakSession existing = coordinator.get(playerId);
    if (existing != null) {
      if (consumer != null) {
        existing.consumers.add(consumer);
      }
      return;
    }
    boolean silentStep = getActiveLevel(player) > 0;
    if (!silentStep && consumer == null) {
      return;
    }
    SneakSession session = new SneakSession(player, playerId, silentStep);
    if (consumer != null) {
      session.consumers.add(consumer);
    }
    if (coordinator.admit(playerId, session)) {
      if (silentStep) {
        applySilentFall(player);
      }
      coordinator.enqueueScan(playerId, session);
    }
  }

  private void dispatchOwnerRefreshes(long now) {
    for (SneakSession session : coordinator.takeRefreshes(HARD_MAX_OWNER_REFRESH_DISPATCHES_PER_TICK)) {
      if (now >= session.nextThreatScanAt) {
        coordinator.enqueueScan(session.playerId, session);
      }
      if (!session.refreshPending.compareAndSet(false, true)) {
        continue;
      }
      if (!AdaptApi.scheduler().runEntity(session.owner, () -> refreshSessionOwned(session))) {
        session.refreshPending.set(false);
        removeUnavailableSession(session);
      }
    }
  }

  private void refreshSessionOwned(SneakSession session) {
    try {
      if (!isSessionValidOwned(session)) {
        stopSession(session, false);
      }
    } finally {
      session.refreshPending.set(false);
    }
  }

  private void dispatchScans(long now) {
    for (SneakSession session : coordinator.takeScans(HARD_MAX_SCAN_DISPATCHES_PER_TICK)) {
      if (!session.scanPending.compareAndSet(false, true)) {
        continue;
      }
      if (!AdaptApi.scheduler().runEntity(session.owner, () -> startScanOwned(session, now))) {
        session.scanPending.set(false);
        removeUnavailableSession(session);
      }
    }
  }

  private void startScanOwned(SneakSession session, long requestedAt) {
    boolean started = false;
    boolean capacityAcquired = false;
    boolean restoreActivationCleanup = false;
    try {
      if (!isSessionValidOwned(session)) {
        stopSession(session, false);
        return;
      }
      long now = Math.max(requestedAt, AdaptApi.clock().millis());
      boolean targetDrop = session.activationCleanupPending.get();
      boolean threatScan = now >= session.nextThreatScanAt;
      if (!targetDrop && !threatScan) {
        return;
      }
      if (!workBudget.tryScanStart(System.nanoTime()) || !scanCapacity.tryAcquire()) {
        coordinator.enqueueScan(session.playerId, session);
        return;
      }
      capacityAcquired = true;

      targetDrop = session.activationCleanupPending.getAndSet(false);
      restoreActivationCleanup = targetDrop;
      threatScan = now >= session.nextThreatScanAt;
      if (!targetDrop && !threatScan) {
        scanCapacity.release();
        capacityAcquired = false;
        return;
      }
      PlayerRef player = session.owner;
      int level = getActiveLevel(player);
      double mobRadius = getStealthRadius(level) * concealScale(player, false);
      double playerRadius = getPlayerDetectionRadius(level) * concealScale(player, true);
      double scanRadius = threatScan ? Math.max(mobRadius, playerRadius) : mobRadius;
      int targetLimit = clampCandidateLimit(getConfig().maxTargetDropEntitiesPerScan);
      int threatLimit = clampCandidateLimit(getConfig().maxThreatEntitiesPerScan);
      int candidateLimit = targetDrop && threatScan ? Math.max(targetLimit, threatLimit)
          : targetDrop ? targetLimit : threatLimit;
      long deadline = now + (getThreatScanCompletionDelayTicks() * 50L);
      ThreatScan scan = new ThreatScan(
          session,
          targetDrop,
          threatScan,
          player.location(),
          player.eyeLocation(),
          mobRadius,
          playerRadius,
          getDetectionLookDotThreshold(),
          getAlmostLookDotMargin(),
          getConfig().allMobsAffectStealthVisibility,
          Set.copyOf(resolveBlacklist()),
          deadline,
          player.eyeLocation().world().blockAt(player.eyeLocation()).lightLevel()
      );
      if (threatScan) {
        session.nextThreatScanAt = now + getThreatScanIntervalMillis();
      }
      session.pendingScan = scan;
      scanAuditQueue.add(scan);
      started = true;
      capacityAcquired = false;
      restoreActivationCleanup = false;
      collectCandidatesOwned(player, scan, scanRadius, candidateLimit);
    } finally {
      if (capacityAcquired) {
        scanCapacity.release();
      }
      if (restoreActivationCleanup) {
        session.activationCleanupPending.set(true);
        coordinator.enqueueScan(session.playerId, session);
      }
      if (!started) {
        session.scanPending.set(false);
      }
    }
  }

  private void collectCandidatesOwned(PlayerRef player, ThreatScan scan, double radius, int candidateLimit) {
    int inspected = 0;
    List<EntityRef> candidates = scan.threatScan
        ? nearbyEntities(scan.center, radius, entity -> entity instanceof MobRef || entity instanceof PlayerRef)
        : nearbyEntities(scan.center, radius, entity -> entity instanceof MobRef);
    for (EntityRef entity : candidates) {
      if (entity.uuid().equals(player.uuid()) || !isCandidateReference(entity, scan)) {
        continue;
      }
      if (++inspected > candidateLimit) {
        scan.markIncomplete();
        break;
      }
      if (!workBudget.tryCandidateHandoff(System.nanoTime())) {
        scan.markIncomplete();
        break;
      }

      scan.reserveCandidate();
      boolean scheduled = AdaptApi.scheduler().runEntity(entity, () -> inspectCandidateOwned(entity, scan));
      if (!scheduled) {
        scan.markIncomplete();
        scan.completeCandidate(null, Observation.NONE, false);
      }
    }
    scan.finishCollecting();
    enqueueCompletedScan(scan, AdaptApi.clock().millis());
  }

  private boolean isCandidateReference(EntityRef entity, ThreatScan scan) {
    if (entity instanceof PlayerRef) {
      return scan.threatScan;
    }
    if (!(entity instanceof MobRef)) {
      return false;
    }
    return scan.targetDrop || scan.threatScan;
  }

  private void inspectCandidateOwned(EntityRef entity, ThreatScan scan) {
    Observation observation = Observation.NONE;
    boolean droppedTarget = false;
    if (!scan.isFinished() && entity instanceof MobRef mob) {
      boolean blacklisted = scan.targetingBlacklist.contains(mob.type());
      LivingRef current = mob.target();
      boolean hunting = current != null && current.uuid().equals(scan.session.playerId);
      if (scan.targetDrop && !blacklisted && hunting && !provokedBy(mob.uuid(), scan.session.playerId)) {
        LoseTarget.dropOwned(mob);
        droppedTarget = true;
        hunting = false;
      }
      if (scan.threatScan && (scan.allMobsAffectStealthVisibility || blacklisted)) {
        observation = observeOwned(mob, scan, scan.mobRadius, hunting);
      }
    } else if (!scan.isFinished() && scan.threatScan && entity instanceof PlayerRef observer
        && observer.gameMode() != GameMode.SPECTATOR) {
      observation = observeOwned(observer, scan, scan.playerRadius, false);
    }
    scan.completeCandidate(entity, observation, droppedTarget);
    enqueueCompletedScan(scan, AdaptApi.clock().millis());
  }

  private Observation observeOwned(LivingRef observer, ThreatScan scan, double radius, boolean hunting) {
    if (!observer.isValid() || observer.isDead()) {
      return Observation.NONE;
    }
    Loc at = observer.location();
    if (!isWithinBox(scan.center, at, radius)) {
      return Observation.NONE;
    }
    double lookDot = getLookDot(observer, scan.targetEye);
    double distance = at.sameWorld(scan.center) ? at.position().subtract(scan.center.position()).length() : radius;
    PlayerRef player = scan.session.owner;
    if (observer instanceof MobRef mob && !DETECTION_SCALES.isEmpty() && distance > radius * detectionScale(player, mob)) {
      return Observation.NONE;
    }
    ThreatLevel level = graced(player, observer,
        getThreatLevel(observer, scan.targetEye, scan.detectThreshold, scan.almostLookDotMargin));
    if (level == ThreatLevel.CAN_DETECT && observer instanceof MobRef mob && keptUnseen(player, mob)) {
      level = ThreatLevel.NONE;
    }
    double aware = hunting ? 1D : awareness(level, lookDot, scan.detectThreshold, scan.almostLookDotMargin,
        distance, radius, scan.light);
    return new Observation(level, aware, observer.eyeLocation().position());
  }

  /**
   * How aware an observer is of the sneaking player, 0 to 1, for the detection HUD. Spotted ({@code CAN_DETECT}) is 1
   * and unseen ({@code NONE}) is 0, exactly as {@link #unseenBy} rules; an observer that almost sees rises with how
   * squarely it faces the player, how close it stands and how much light the player is in, and never reaches 1.
   */
  static double awareness(ThreatLevel level, double lookDot, double detectThreshold, double almostMargin,
                          double distance, double radius, int light) {
    if (level == ThreatLevel.CAN_DETECT) {
      return 1D;
    }
    if (level != ThreatLevel.ALMOST_DETECT) {
      return 0D;
    }
    double almostThreshold = Math.max(-1D, detectThreshold - almostMargin);
    double span = detectThreshold - almostThreshold;
    double facing = span <= 1.0E-6D ? 1D : clampFinite((lookDot - almostThreshold) / span, 0D, 1D, 0D);
    double near = 1D - clampFinite(distance / Math.max(1D, radius), 0D, 1D, 1D);
    double lit = clampFinite(light / 15D, 0D, 1D, 0D);
    return Math.min(AWARE_CEILING, 0.15D + (0.45D * facing) + (0.2D * near) + (0.15D * lit));
  }

  private void auditScans(long now) {
    for (int index = 0; index < HARD_MAX_SCAN_AUDITS_PER_TICK; index++) {
      ThreatScan scan = scanAuditQueue.poll();
      if (scan == null) {
        return;
      }
      if (scan.isFinished() || scan.isCompletionQueued()) {
        continue;
      }
      enqueueCompletedScan(scan, now);
      if (!scan.isCompletionQueued()) {
        scanAuditQueue.add(scan);
      }
    }
  }

  private void enqueueCompletedScan(ThreatScan scan, long now) {
    if (scan.tryQueueCompletion(now)) {
      completedScans.add(scan);
    }
  }

  private void dispatchScanCompletions() {
    for (int index = 0; index < HARD_MAX_SCAN_COMPLETIONS_PER_TICK; index++) {
      ThreatScan scan = completedScans.poll();
      if (scan == null) {
        return;
      }
      if (scan.isFinished()) {
        continue;
      }
      if (!AdaptApi.scheduler().runEntity(scan.session.owner, () -> finishScanOwned(scan))) {
        removeUnavailableSession(scan.session);
      }
    }
  }

  /**
   * Sends {@code player} the detection HUD for this scan: the most aware observer opens the eye and each aware observer
   * gets an edge wedge. Concealment shuts the eye whatever is near. Unchanged scans send nothing.
   */
  private void showDetection(SneakSession session, ThreatSnapshot snapshot, boolean concealed) {
    PlayerRef player = session.owner;
    if (!ScreenPort.current().renders(player)) {
      return;
    }
    List<Map.Entry<UUID, Double>> aware = new ArrayList<>();
    if (!concealed) {
      for (Map.Entry<UUID, Double> entry : snapshot.awareness.entrySet()) {
        if (entry.getValue() > 0D) {
          aware.add(entry);
        }
      }
      aware.sort(Map.Entry.<UUID, Double>comparingByValue().reversed());
    }
    int count = Math.min(MAX_DETECTION_SOURCES, aware.size());
    FxArgs.Builder args = FxArgs.builder()
        .number(HudWidgets.VALUE, count == 0 ? 0D : aware.get(0).getValue())
        .integer(HudWidgets.COUNT, count);
    for (int index = 0; index < count; index++) {
      Map.Entry<UUID, Double> entry = aware.get(index);
      args.entity(HudWidgets.SOURCE + index, entry.getKey())
          .vector(HudWidgets.AT + index, snapshot.positions.get(entry.getKey()))
          .number(HudWidgets.AWARE + index, entry.getValue());
    }
    FxArgs built = args.build();
    if (built.equals(session.lastDetection)) {
      return;
    }
    session.lastDetection = built;
    ScreenPort.current().hud(player, HudWidgets.DETECTION, built);
  }

  private void clearDetection(SneakSession session) {
    if (session.lastDetection != null) {
      session.lastDetection = null;
      ScreenPort.current().clearHud(session.owner, HudWidgets.DETECTION);
    }
  }

  private void finishScanOwned(ThreatScan scan) {
    if (!scan.finish()) {
      return;
    }
    scanCapacity.release();
    SneakSession session = scan.session;
    if (session.pendingScan == scan) {
      session.pendingScan = null;
    }
    session.scanPending.set(false);
    if (!isSessionValidOwned(session)) {
      stopSession(session, false);
      return;
    }

    PlayerRef player = session.owner;
    if (session.silentStep) {
      applySilentFall(player);
    }
    int targetDrops = scan.targetDrops();
    if (targetDrops > 0) {
      xp(player, getConfig().xpPerTargetDrop * targetDrops);
    }
    if (scan.threatScan) {
      boolean completeSnapshot = scan.hasCompleteSnapshot();
      boolean forcedConcealment = isForcedConcealed(player);
      boolean wasHidden = session.threatStateKnown && !session.detected;
      session.threatStateKnown = completeSnapshot || forcedConcealment;
      session.detected = detectedAfterScan(forcedConcealment, completeSnapshot, scan.snapshot.canDetect());
      if (wasHidden && session.detected) {
        prune(REVEALED_AT);
        REVEALED_AT.put(session.playerId, AdaptApi.clock().millis());
      }
      pruneSightings(session.playerId);
    }
    if (scan.threatScan && session.silentStep) {
      boolean forcedConcealment = isForcedConcealed(player);
      if (preferenceEnabled(player, STATUS)) {
        String state = (session.detected ? Text.key("adapt.stealthcore.preferences.preference_detected") : Text.key("adapt.stealthcore.preferences.preference_hidden")).resolve();
        if (!HudStatus.toggle(player.uuid(), this, !session.detected)) {
          HudStatus.ambient(player, AMBIENT_STATUS, state);
        }
      }
      showDetection(session, scan.snapshot, forcedConcealment);
      if (forcedConcealment) {
        applyDimming(player, getActiveLevel(player));
        clearThreatGlows(player, session, false);
      } else {
        if (scan.snapshot.canDetect()) {
          clearDimming(player);
        } else {
          applyDimming(player, getActiveLevel(player));
        }
        updateThreatGlows(session, scan.snapshot);
      }
    }
    if (session.activationCleanupPending.get() || AdaptApi.clock().millis() >= session.nextThreatScanAt) {
      coordinator.enqueueScan(session.playerId, session);
    }
  }

  private void pruneSightings(UUID player) {
    long now = AdaptApi.clock().millis();
    Map<UUID, Sight> sights = sightings.get(player);
    if (sights != null) {
      sights.values().removeIf((Sight sight) -> now - sight.last() > SIGHT_GAP_MILLIS);
    }
    Map<UUID, Spot> spots = spotted.get(player);
    if (spots != null) {
      spots.values().removeIf((Spot spot) -> now - spot.at() > SIGHT_GAP_MILLIS);
    }
  }

  private void retireScan(ThreatScan scan) {
    if (scan == null || !scan.finish()) {
      return;
    }
    scanCapacity.release();
    SneakSession session = scan.session;
    if (session.pendingScan == scan) {
      session.pendingScan = null;
    }
    session.scanPending.set(false);
  }

  private void removeUnavailableSession(SneakSession session) {
    if (!coordinator.remove(session.playerId, session)) {
      return;
    }
    session.active.set(false);
    session.discardGlowOperations.set(true);
    retireScan(session.pendingScan);
    clearDetection(session);
    removeSilentFall(session.owner);
    dimmed.remove(session.playerId);
    threatGlows.remove(session.playerId);
    redThreatCooldown.clear(session.playerId);
  }

  private boolean isSessionValidOwned(SneakSession session) {
    PlayerRef player = session.owner;
    return session.active.get()
        && coordinator.isCurrent(session.playerId, session)
        && player.isOnline()
        && !player.isDead()
        && (player.isSneaking() || isForcedConcealed(player))
        && stillTracked(session);
  }

  /**
   * A Silent Step session lasts while Silent Step is active, a tracking-only one while a consumer still is. Either ends
   * when Silent Step comes or goes, so the next session opens with the right effects.
   */
  private boolean stillTracked(SneakSession session) {
    PlayerRef player = session.owner;
    boolean silentStep = getActiveLevel(player) > 0;
    if (silentStep != session.silentStep) {
      return false;
    }
    if (silentStep) {
      return true;
    }
    session.consumers.removeIf((Adaptation<?> consumer) -> consumer.getActiveLevel(player) <= 0);
    return !session.consumers.isEmpty();
  }

  private boolean isForcedConcealed(PlayerRef player) {
    return forcedConcealment(
        player.isInvisible(),
        StealthFx.veiled(player),
        shadowDecoy.get().hasActiveDecoy(player.uuid()),
        smokePellet.get().isConcealed(player)
    );
  }

  static boolean forcedConcealment(boolean invisible, boolean invisibilityEffect, boolean activeDecoy,
                                   boolean smokeConcealed) {
    return invisible || invisibilityEffect || activeDecoy || smokeConcealed;
  }

  private void stopSession(PlayerRef player) {
    stopSession(player, false);
  }

  private void clearResidualConcealment(PlayerRef player, UUID playerId) {
    if (dimmed.isEmpty() && threatGlows.isEmpty()) {
      return;
    }
    if (!dimmed.containsKey(playerId) && !threatGlows.containsKey(playerId)) {
      return;
    }

    stopSession(player, false);
  }

  private void stopSession(PlayerRef player, boolean discardGlows) {
    HudStatus.clearAmbient(player, AMBIENT_STATUS);
    HudStatus.clear(player.uuid(), this, HudGlyph.TOGGLE);
    UUID playerId = player.uuid();
    SneakSession session = coordinator.get(playerId);
    if (session == null) {
      redThreatCooldown.clear(playerId);
      clearDimming(player);
      clearThreatGlows(player, null, true);
      return;
    }
    stopSession(session, discardGlows);
  }

  private void stopSession(SneakSession session, boolean discardGlows) {
    HudStatus.clearAmbient(session.owner, AMBIENT_STATUS);
    HudStatus.clear(session.playerId, this, HudGlyph.TOGGLE);
    if (!coordinator.remove(session.playerId, session)) {
      session.active.set(false);
      session.discardGlowOperations.set(true);
      retireScan(session.pendingScan);
      return;
    }
    session.active.set(false);
    session.discardGlowOperations.set(discardGlows);
    retireScan(session.pendingScan);
    if (!session.silentStep) {
      return;
    }
    clearDetection(session);
    redThreatCooldown.clear(session.playerId);
    removeSilentFall(session.owner);
    clearDimming(session.owner);
    clearThreatGlows(session.owner, session, discardGlows);
  }

  private boolean isWithinBox(Loc center, Loc other, double radius) {
    return center.sameWorld(other)
        && Math.abs(center.x() - other.x()) <= radius
        && Math.abs(center.y() - other.y()) <= radius
        && Math.abs(center.z() - other.z()) <= radius;
  }

  private void applySilentFall(PlayerRef player) {
    AdaptAttributeService.get().apply(player, getId().toString(), SLOT_FALL, Attributes.SAFE_FALL_DISTANCE,
        getSafeFallBlocks(getActiveLevel(player)), AttributeOperation.ADD_VALUE);
  }

  private double getSafeFallBlocks(int level) {
    return Math.max(0D, level * getConfig().safeFallBlocksPerLevel);
  }

  private void removeSilentFall(PlayerRef player) {
    AdaptAttributeService.get().remove(player, getId().toString(), SLOT_FALL, Attributes.SAFE_FALL_DISTANCE);
  }

  private void applyDimming(PlayerRef player, int level) {
    if (ScreenPort.current().play(player, new ScreenFx(AdaptIds.ScreenEffects.SCREEN_VIGNETTE, VIGNETTE_STRENGTH,
        VIGNETTE_FADE_IN_TICKS, -1, VIGNETTE_FADE_OUT_TICKS, null))) {
      return;
    }
    // Vanilla Darkness hides the horizon, even with night vision. Keep that fallback opt-in.
    if (!getConfig().darknessWhileHidden) {
      return;
    }
    int duration = getDimDurationTicks(level);
    int amplifier = getConfig().dimAmplifier;
    EffectInstance current = player.effect(DARKNESS);
    if (current != null && (current.durationTicks() == EffectInstance.INFINITE || current.durationTicks() > duration
        || current.amplifier() > amplifier || !dimmed.containsKey(player.uuid()))) {
      return;
    }
    if (player.addEffect(EffectInstance.of(DARKNESS, duration, amplifier).withParticles(false).withIcon(false))) {
      dimmed.put(player.uuid(), new DimState(amplifier, duration));
    }
  }

  private void clearDimming(PlayerRef player) {
    DimState state = dimmed.remove(player.uuid());
    clearDimmingOwned(player, state);
  }

  private void clearDimmingOwned(PlayerRef player, DimState state) {
    ScreenPort.current().stop(player, AdaptIds.ScreenEffects.SCREEN_VIGNETTE);
    if (state == null) {
      return;
    }

    EffectInstance current = player.effect(DARKNESS);
    if (current != null
        && current.amplifier() == state.amplifier
        && current.durationTicks() != EffectInstance.INFINITE && current.durationTicks() <= state.duration) {
      player.removeEffect(DARKNESS);
    }
  }

  private void updateThreatGlows(SneakSession session, ThreatSnapshot snapshot) {
    PlayerRef player = session.owner;
    if (!getConfig().showThreatGlows || !preferenceEnabled(player, GLOWS)) {
      clearThreatGlows(player, session, false);
      return;
    }

    if (MarkPort.current().renders(player)) {
      markThreats(session, snapshot);
      return;
    }

    if (!glow().isAvailable()) {
      threatGlows.remove(session.playerId);
      return;
    }

    UUID viewerId = session.playerId;
    Map<UUID, ThreatGlow> active = threatGlows.computeIfAbsent(viewerId, key -> new ConcurrentHashMap<>());
    for (Map.Entry<UUID, ThreatGlow> entry : active.entrySet()) {
      if (snapshot.threats.containsKey(entry.getKey())) {
        continue;
      }

      ThreatGlow stale = entry.getValue();
      GlowOperation operation = new GlowOperation(
          session,
          entry.getKey(),
          stale.entity,
          stale.runtimeEntityId,
          player,
          null,
          true
      );
      if (queueGlowOperation(operation, true)) {
        active.remove(entry.getKey(), stale);
      }
    }

    for (Map.Entry<UUID, ThreatLevel> entry : snapshot.threats.entrySet()) {
      UUID entityId = entry.getKey();
      ThreatLevel desired = entry.getValue();
      EntityRef entity = snapshot.entities.get(entityId);
      Integer runtimeEntityId = snapshot.runtimeEntityIds.get(entityId);
      if (entity == null || runtimeEntityId == null) {
        continue;
      }

      ThreatGlow current = active.get(entityId);
      if (current != null && current.level == desired && current.runtimeEntityId == runtimeEntityId
          && current.entity.equals(entity)) {
        continue;
      }

      if (desired == ThreatLevel.CAN_DETECT
          && (current == null || current.level != ThreatLevel.CAN_DETECT)
          && redThreatCooldown.isReady(viewerId, 1000L)) {
        redThreatCooldown.mark(viewerId);
        fx(player.location(), FxPriority.COMBAT, FxKind.FUNCTIONAL, player).sound(Sounds.BLOCK_NOTE_BLOCK_PLING, 0.3F, 0.5F);
      }

      if (current != null && !current.entity.equals(entity)) {
        GlowOperation unset = new GlowOperation(
            session,
            entityId,
            current.entity,
            current.runtimeEntityId,
            player,
            null,
            true
        );
        if (!queueGlowOperation(unset, true)) {
          continue;
        }
      }
      GlowOperation set = new GlowOperation(
          session,
          entityId,
          entity,
          runtimeEntityId,
          player,
          desired,
          false
      );
      if ((current != null || active.size() < HARD_MAX_CANDIDATES_PER_SCAN)
          && queueGlowOperation(set, true)) {
        active.put(entityId, new ThreatGlow(entity, runtimeEntityId, desired));
      }
    }

    if (active.isEmpty()) {
      threatGlows.remove(viewerId, active);
    }
  }

  /**
   * The client-drawn threat view: each observer outlined in its exact threat colour, and the hidden vignette pulsing
   * red when one spots the player.
   */
  private void markThreats(SneakSession session, ThreatSnapshot snapshot) {
    PlayerRef player = session.owner;
    Map<UUID, ThreatGlow> active = threatGlows.computeIfAbsent(session.playerId, key -> new ConcurrentHashMap<>());
    for (UUID stale : active.keySet()) {
      if (!snapshot.threats.containsKey(stale)) {
        active.remove(stale);
        MarkPort.current().clearViewerKey(THREAT_CHANNEL, stale.toString(), session.playerId);
      }
    }
    for (Map.Entry<UUID, ThreatLevel> entry : snapshot.threats.entrySet()) {
      EntityRef entity = snapshot.entities.get(entry.getKey());
      Integer runtimeEntityId = snapshot.runtimeEntityIds.get(entry.getKey());
      if (entity == null) {
        continue;
      }
      ThreatLevel level = entry.getValue();
      ThreatGlow previous = active.put(entry.getKey(), new ThreatGlow(entity, runtimeEntityId == null ? -1 : runtimeEntityId, level));
      MarkPort.current().entity(THREAT_CHANNEL, entry.getKey().toString(), player, entity,
          StealthFx.outline(level == ThreatLevel.CAN_DETECT ? StealthFx.THREAT : StealthFx.WARY), THREAT_MARK_TICKS);
      if (level == ThreatLevel.CAN_DETECT && (previous == null || previous.level != ThreatLevel.CAN_DETECT)
          && redThreatCooldown.isReady(session.playerId, 1000L)) {
        redThreatCooldown.mark(session.playerId);
        ScreenPort.current().play(player, ScreenFx.pulse(AdaptIds.ScreenEffects.SCREEN_VIGNETTE, 0.8F, 10)
            .color(StealthFx.THREAT));
        fx(player.location(), FxPriority.COMBAT, FxKind.FUNCTIONAL, player).sound(Sounds.BLOCK_NOTE_BLOCK_PLING, 0.3F, 0.5F);
      }
    }
  }

  private void clearThreatGlows(PlayerRef player, SneakSession session, boolean discard) {
    UUID playerId = player.uuid();
    Map<UUID, ThreatGlow> active = threatGlows.remove(playerId);
    if (active == null || active.isEmpty()) {
      return;
    }
    if (discard || session == null || !glow().isAvailable()) {
      return;
    }

    for (Map.Entry<UUID, ThreatGlow> entry : active.entrySet()) {
      ThreatGlow glow = entry.getValue();
      GlowOperation operation = new GlowOperation(
          session,
          entry.getKey(),
          glow.entity,
          glow.runtimeEntityId,
          player,
          null,
          true
      );
      queueGlowOperation(operation, false);
    }
  }

  private boolean queueGlowOperation(GlowOperation operation, boolean budgeted) {
    if (budgeted && !workBudget.tryGlowOperation(System.nanoTime())) {
      return false;
    }
    StealthGlowKey key = new StealthGlowKey(operation.session.playerId, operation.runtimeEntityId);
    return glowQueue.offer(key, operation);
  }

  private void clearThreatGlowsImmediate(PlayerRef player, Map<UUID, ThreatGlow> active) {
    MarkPort.current().clearViewer(THREAT_CHANNEL, player.uuid());
    if (active == null || active.isEmpty()) {
      return;
    }
    for (Map.Entry<UUID, ThreatGlow> entry : active.entrySet()) {
      ThreatGlow glow = entry.getValue();
      glow().unset(
          GlowLayers.STEALTH_THREAT,
          entry.getKey(),
          glow.runtimeEntityId,
          player
      );
    }
  }

  private void dispatchGlowOperations() {
    for (GlowOperation operation : glowQueue.take(HARD_MAX_GLOW_HANDOFFS_PER_TICK)) {
      if (operation.session.discardGlowOperations.get()) {
        continue;
      }
      if (!operation.cleanup
          && !coordinator.isCurrent(operation.session.playerId, operation.session)) {
        rollbackGlowSet(operation);
        continue;
      }
      EntityRef schedulerOwner = operation.level == null ? operation.viewer : operation.entity;
      if (!AdaptApi.scheduler().runEntity(schedulerOwner, () -> applyGlowOwned(operation)) && operation.level != null) {
        rollbackGlowSet(operation);
      }
    }
  }

  private void rollbackGlowSet(GlowOperation operation) {
    Map<UUID, ThreatGlow> active = threatGlows.get(operation.session.playerId);
    if (active == null) {
      return;
    }
    ThreatGlow current = active.get(operation.entityUuid);
    if (current != null
        && current.entity.equals(operation.entity)
        && current.runtimeEntityId == operation.runtimeEntityId
        && current.level == operation.level) {
      active.remove(operation.entityUuid, current);
    }
  }

  private void applyGlowOwned(GlowOperation operation) {
    ViewerGlowPort glow = glow();
    if (!glow.isAvailable()) {
      if (operation.level != null) {
        rollbackGlowSet(operation);
      }
      return;
    }
    boolean applied;
    if (operation.level == null) {
      applied = glow.unset(
          GlowLayers.STEALTH_THREAT,
          operation.entityUuid,
          operation.runtimeEntityId,
          operation.viewer
      );
    } else {
      applied = glow.set(
          GlowLayers.STEALTH_THREAT,
          operation.entity,
          operation.viewer,
          getThreatColor(operation.level)
      );
    }
    if (!applied && operation.level != null) {
      rollbackGlowSet(operation);
    }
  }

  private ThreatLevel getThreatLevel(LivingRef observer, Loc targetEye, double detectThreshold,
                                     double almostLookDotMargin) {
    double lookDot = getLookDot(observer, targetEye);
    double almostThreshold = Math.max(-1D, detectThreshold - almostLookDotMargin);
    if (lookDot < almostThreshold) {
      return ThreatLevel.NONE;
    }

    boolean hasLineOfSight = hasLineOfSight(observer, targetEye);
    if (!hasLineOfSight) {
      return ThreatLevel.NONE;
    }

    return canObserverDetect(lookDot, hasLineOfSight, detectThreshold)
        ? ThreatLevel.CAN_DETECT
        : ThreatLevel.ALMOST_DETECT;
  }

  static boolean canObserverDetect(double lookDot, boolean hasLineOfSight, double detectThreshold) {
    return hasLineOfSight && lookDot >= detectThreshold;
  }

  private double getDetectionLookDotThreshold() {
    return clampFinite(getConfig().detectionLookDotThreshold, -1D, 1D, 0.2D);
  }

  private double getAlmostLookDotMargin() {
    return clampFinite(getConfig().almostLookDotMargin, 0D, 2D, 0.2D);
  }

  private long getThreatScanIntervalMillis() {
    return clampInterval(
        getConfig().threatScanIntervalMillis,
        MIN_THREAT_SCAN_INTERVAL_MILLIS,
        MAX_THREAT_SCAN_INTERVAL_MILLIS
    );
  }

  private int getThreatScanCompletionDelayTicks() {
    return Math.max(1, Math.min(HARD_MAX_SCAN_COMPLETION_DELAY_TICKS, getConfig().threatScanCompletionDelayTicks));
  }

  static int clampCandidateLimit(int configured) {
    return Math.max(1, Math.min(HARD_MAX_CANDIDATES_PER_SCAN, configured));
  }

  static long clampInterval(long configured, long minimum, long maximum) {
    return Math.max(minimum, Math.min(maximum, configured));
  }

  static double clampFinite(double configured, double minimum, double maximum, double fallback) {
    if (!Double.isFinite(configured)) {
      return fallback;
    }
    return Math.max(minimum, Math.min(maximum, configured));
  }

  private GlowColor getThreatColor(ThreatLevel level) {
    return switch (level) {
      case CAN_DETECT -> GlowColor.RED;
      case ALMOST_DETECT -> GlowColor.GRAY;
      default -> GlowColor.WHITE;
    };
  }

  private double getLookDot(LivingRef observer, Loc targetEye) {
    Loc observerEye = observer.eyeLocation();
    Vec3 look = observerEye.direction().normalize();
    Vec3 toTarget = targetEye.position().subtract(observerEye.position());
    if (toTarget.lengthSquared() <= 0.0001) {
      return 1;
    }

    return look.dot(toTarget.normalize());
  }

  /** Paper's LivingEntity#hasLineOfSight(Location): no collidable block between the eye and the point, within 128 blocks. */
  static boolean hasLineOfSight(LivingRef observer, Loc target) {
    Loc eye = observer.eyeLocation();
    if (!eye.sameWorld(target)) {
      return false;
    }
    Vec3 path = target.position().subtract(eye.position());
    double distance = path.length();
    if (distance > LINE_OF_SIGHT_RANGE) {
      return false;
    }
    return distance < 1.0E-6D || eye.world().rayTraceBlockHit(eye.position(), path, distance, false) == null;
  }

  /** Living entities in the box around {@code center}; none when a Folia region does not own the whole box. */
  public static List<EntityRef> nearbyEntities(Loc center, double radius, Predicate<EntityRef> filter) {
    if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(center, radius, radius)) {
      return new ArrayList<>();
    }
    return center.world().entitiesIn(Box.around(center.position(), radius, radius, radius),
        entity -> entity instanceof LivingRef && filter.test(entity));
  }

  /** Whether mobs of {@code type} see through Silent Step and every stealth that works as it does. */
  public boolean isTargetBlacklistType(Id type) {
    return type != null && resolveBlacklist().contains(type);
  }

  private synchronized Set<Id> resolveBlacklist() {
    List<String> source = getConfig().targetingBlacklistTypes;
    if (source == null) {
      source = List.of();
    }
    Set<Id> cache = blacklistCache;
    if (cache != null && source == blacklistSource) {
      return cache;
    }

    Set<Id> built = new HashSet<>();
    for (String raw : source) {
      if (raw == null || raw.isBlank()) {
        continue;
      }

      try {
        Id type = Id.minecraft(raw.trim().toLowerCase(Locale.ROOT));
        if (AdaptApi.platform().host().registries().exists(RegistryKind.ENTITY_TYPE, type)) {
          built.add(type);
        }
      } catch (IllegalArgumentException ignored) {
      }
    }

    blacklistSource = source;
    blacklistCache = Set.copyOf(built);
    return blacklistCache;
  }

  private static ViewerGlowPort glow() {
    return ViewerGlowPort.current();
  }

  private double getStealthRadius(int level) {
    double configured = getConfig().radiusBase + (getTierPercent(level) * getConfig().radiusFactor);
    return clampFinite(configured, 1D, HARD_MAX_STEALTH_RADIUS, 1D);
  }

  private double getTierPercent(int level) {
    return tierPercent(level, getMaxLevel());
  }

  static double tierPercent(int level, int maxLevel) {
    if (maxLevel <= 1) {
      return level >= 1 ? 1D : 0D;
    }
    return Math.min(1D, Math.max(0D, (level - 1D) / (maxLevel - 1D)));
  }

  private double getPlayerDetectionRadius(int level) {
    double configured = getConfig().playerDetectionRadiusBase
        + (getLevelPercent(level) * getConfig().playerDetectionRadiusFactor);
    return clampFinite(configured, 1D, HARD_MAX_DETECTION_RADIUS, 1D);
  }

  private int getDimDurationTicks(int level) {
    double configured = getConfig().dimDurationTicksBase
        + (getLevelPercent(level) * getConfig().dimDurationTicksFactor);
    if (!Double.isFinite(configured)) {
      return HARD_MIN_DIM_DURATION_TICKS;
    }
    return Math.max(HARD_MIN_DIM_DURATION_TICKS, (int) Math.round(configured));
  }

  private double getMobBackstabMultiplier(int level) {
    return getConfig().mobBackstabBase + (getTierPercent(level) * getConfig().mobBackstabFactor);
  }

  private double getPlayerBackstabMultiplier(int level) {
    return getConfig().playerBackstabBase + (getTierPercent(level) * getConfig().playerBackstabFactor);
  }

  public interface ConcealRule {
    @Nullable Conceal of(PlayerRef player);
  }

  public record Conceal(boolean upright, boolean sprinting, double rangeScale, double noticeRange, boolean mobsOnly) {
  }

  public interface SpottedHandler {
    boolean spotted(PlayerRef player, MobRef observer);
  }

  private record Shot(UUID shooter, long until) {
  }

  private record UnseenHit(PlayerRef player, long at, long dispatch) {
  }

  private record Sight(long first, long last) {
  }

  private record Spot(boolean kept, long at) {
  }

  private static final class LoseWatch {
    private final PlayerRef player;
    private final long millis;
    private final long startedAt;
    private final Map<UUID, Long> lastSeen = new ConcurrentHashMap<>();
    private volatile long until;
    private volatile long nextSweepAt;

    private LoseWatch(PlayerRef player, long millis, long startedAt) {
      this.player = player;
      this.millis = millis;
      this.startedAt = startedAt;
    }
  }

  public enum ThreatLevel {
    NONE,
    ALMOST_DETECT,
    CAN_DETECT
  }

  @ConfigDescription("Core stealth detection. Sneaking uses observer awareness, while invisibility or an active Shadow Decoy always counts as undetected.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Radius Base for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusBase = 6;
    @ConfigDoc(value = "Controls Radius Factor for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusFactor = 8;
    @ConfigDoc(value = "Controls Player Detection Radius Base for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double playerDetectionRadiusBase = 10;
    @ConfigDoc(value = "Controls Player Detection Radius Factor for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double playerDetectionRadiusFactor = 14;
    @ConfigDoc(value = "Apply vanilla Darkness while hidden on clients without a vignette.", impact = "When off, sneaking keeps the world in view.")
    boolean darknessWhileHidden = false;
    @ConfigDoc(value = "Controls Dim Duration Ticks Base for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double dimDurationTicksBase = 20;
    @ConfigDoc(value = "Controls Dim Duration Ticks Factor for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double dimDurationTicksFactor = 20;
    @ConfigDoc(value = "Controls Dim Amplifier for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int dimAmplifier = 0;
    @ConfigDoc(value = "Controls Mob Backstab Base for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double mobBackstabBase = 1.25;
    @ConfigDoc(value = "Controls Mob Backstab Factor for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double mobBackstabFactor = 0.75;
    @ConfigDoc(value = "Controls Player Backstab Base for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double playerBackstabBase = 1.1;
    @ConfigDoc(value = "Controls Player Backstab Factor for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double playerBackstabFactor = 0.5;
    @ConfigDoc(value = "Controls Xp Per Target Drop for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerTargetDrop = 2;
    @ConfigDoc(value = "Controls Xp Per Bonus Damage for the Stealth adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerBonusDamage = 3.0;
    @ConfigDoc(value = "Shows nearby threats with per-player glowing while sneaking (red = can detect, gray = almost).", impact = "Enable to get visual awareness of entities that can or almost can spot you.")
    boolean showThreatGlows = true;
    @ConfigDoc(value = "Look-dot margin below the full detection threshold used for gray 'almost detect' glow.", impact = "Higher values make gray warnings appear earlier; lower values make warnings stricter.")
    double almostLookDotMargin = 0.2;
    @ConfigDoc(value = "Look-dot threshold for stealth visibility checks while sneaking.", impact = "Lower values make crossing an entity's view count as seen more easily; higher values require a more direct look.")
    double detectionLookDotThreshold = 0.2;
    @ConfigDoc(value = "If true, all nearby mobs (including passive) can break hidden state when they have line-of-sight.", impact = "Enable to prevent stealth from feeling hidden in front of passive mobs like pigs.")
    boolean allMobsAffectStealthVisibility = true;
    @ConfigDoc(value = "Entity types that are NOT ignored by stealth targeting suppression.", impact = "Mobs listed here can still detect or target sneaking players using Stealth.")
    List<String> targetingBlacklistTypes = new ArrayList<>(DEFAULT_TARGETING_BLACKLIST);
    @ConfigDoc(value = "Extra blocks a sneaking player may fall without damage, per level of Silent Step.", impact = "Higher values soften longer falls while sneaking.")
    double safeFallBlocksPerLevel = 2;
    @ConfigDoc(value = "Milliseconds a mob the player hurt may keep targeting them while they sneak.", impact = "Higher values let struck mobs fight back for longer.")
    long retaliationMemoryMillis = 10_000;
    @ConfigDoc(value = "Milliseconds between nearby threat-awareness scans while sneaking.", impact = "Lower values update threat glows faster but increase nearby-entity scan frequency.")
    long threatScanIntervalMillis = 250;
    @ConfigDoc(value = "Maximum mobs inspected by each target-drop scan.", impact = "Caps per-player work in dense farms while keeping the closest scheduler-provided candidates responsive.")
    int maxTargetDropEntitiesPerScan = 32;
    @ConfigDoc(value = "Maximum mobs and players inspected by each threat-awareness scan.", impact = "Caps cross-entity dispatch in dense hubs; higher values improve awareness coverage at greater scheduler cost.")
    int maxThreatEntitiesPerScan = 32;
    @ConfigDoc(value = "Ticks allowed for secondary entity threat checks to complete before applying partial results.", impact = "Small values keep the HUD responsive without waiting indefinitely for retired or migrating entities.")
    int threatScanCompletionDelayTicks = 2;

    public Config() {
      baseCost = 1;
      costFactor = 0.5;
      maxLevel = 3;
      initialCost = 1;
    }
  }

  private record Provocation(UUID player, long until) {
  }

  private static class DimState {
    private final int amplifier;
    private final int duration;

    private DimState(int amplifier, int duration) {
      this.amplifier = amplifier;
      this.duration = duration;
    }
  }

  private static class ThreatGlow {
    private final EntityRef entity;
    private final int runtimeEntityId;
    private final ThreatLevel level;

    private ThreatGlow(EntityRef entity, int runtimeEntityId, ThreatLevel level) {
      this.entity = entity;
      this.runtimeEntityId = runtimeEntityId;
      this.level = level;
    }
  }

  private static class GlowOperation {
    private final SneakSession session;
    private final UUID entityUuid;
    private final EntityRef entity;
    private final int runtimeEntityId;
    private final PlayerRef viewer;
    private final ThreatLevel level;
    private final boolean cleanup;

    private GlowOperation(SneakSession session, UUID entityUuid, EntityRef entity, int runtimeEntityId,
                          PlayerRef viewer, ThreatLevel level, boolean cleanup) {
      this.session = session;
      this.entityUuid = entityUuid;
      this.entity = entity;
      this.runtimeEntityId = runtimeEntityId;
      this.viewer = viewer;
      this.level = level;
      this.cleanup = cleanup;
    }
  }

  private static class SneakSession {
    private final PlayerRef owner;
    private final UUID playerId;
    private final AtomicBoolean active = new AtomicBoolean(true);
    private final long startedAtMillis = AdaptApi.clock().millis();
    private final AtomicBoolean refreshPending = new AtomicBoolean();
    private final AtomicBoolean scanPending = new AtomicBoolean();
    private final AtomicBoolean activationCleanupPending;
    private final AtomicBoolean discardGlowOperations = new AtomicBoolean();
    /** Whether Silent Step's own effects run; false for a session that only tracks detection for consumers. */
    private final boolean silentStep;
    private final Set<Adaptation<?>> consumers = ConcurrentHashMap.newKeySet();
    private volatile long nextThreatScanAt;
    private volatile ThreatScan pendingScan;
    private volatile boolean threatStateKnown;
    private volatile boolean detected = true;
    private volatile FxArgs lastDetection;

    private SneakSession(PlayerRef owner, UUID playerId, boolean silentStep) {
      this.owner = owner;
      this.playerId = playerId;
      this.silentStep = silentStep;
      this.activationCleanupPending = new AtomicBoolean(silentStep);
    }
  }

  private static class ThreatScan {
    private final SneakSession session;
    private final boolean targetDrop;
    private final boolean threatScan;
    private final Loc center;
    private final Loc targetEye;
    private final double mobRadius;
    private final double playerRadius;
    private final double detectThreshold;
    private final double almostLookDotMargin;
    private final boolean allMobsAffectStealthVisibility;
    private final Set<Id> targetingBlacklist;
    private final long deadline;
    private final int light;
    private final ThreatSnapshot snapshot = new ThreatSnapshot();
    private boolean collecting = true;
    private boolean completionQueued;
    private boolean finished;
    private boolean incomplete;
    private int remaining;
    private int targetDrops;

    private ThreatScan(SneakSession session, boolean targetDrop, boolean threatScan, Loc center,
                       Loc targetEye, double mobRadius, double playerRadius, double detectThreshold,
                       double almostLookDotMargin, boolean allMobsAffectStealthVisibility,
                       Set<Id> targetingBlacklist, long deadline, int light) {
      this.session = session;
      this.targetDrop = targetDrop;
      this.threatScan = threatScan;
      this.center = center;
      this.targetEye = targetEye;
      this.mobRadius = mobRadius;
      this.playerRadius = playerRadius;
      this.detectThreshold = detectThreshold;
      this.almostLookDotMargin = almostLookDotMargin;
      this.allMobsAffectStealthVisibility = allMobsAffectStealthVisibility;
      this.targetingBlacklist = targetingBlacklist;
      this.deadline = deadline;
      this.light = light;
    }

    private synchronized void reserveCandidate() {
      if (!finished) {
        remaining++;
      }
    }

    private synchronized void markIncomplete() {
      incomplete = true;
    }

    private synchronized void completeCandidate(EntityRef entity, Observation observation, boolean droppedTarget) {
      if (finished) {
        return;
      }
      if (entity != null) {
        snapshot.add(entity, observation);
      }
      if (droppedTarget) {
        targetDrops++;
      }
      remaining = Math.max(0, remaining - 1);
    }

    private synchronized void finishCollecting() {
      collecting = false;
    }

    private synchronized boolean tryQueueCompletion(long now) {
      if (finished || completionQueued) {
        return false;
      }
      if ((collecting || remaining > 0) && now < deadline) {
        return false;
      }
      completionQueued = true;
      return true;
    }

    private synchronized boolean isCompletionQueued() {
      return completionQueued;
    }

    private synchronized boolean isFinished() {
      return finished;
    }

    private synchronized boolean finish() {
      if (finished) {
        return false;
      }
      finished = true;
      return true;
    }

    private synchronized int targetDrops() {
      return targetDrops;
    }

    private synchronized boolean hasCompleteSnapshot() {
      return !incomplete && !collecting && remaining == 0;
    }
  }

  private record Observation(ThreatLevel level, double aware, Vec3 at) {
    private static final Observation NONE = new Observation(ThreatLevel.NONE, 0D, null);
  }

  private static class ThreatSnapshot {
    private final Map<UUID, ThreatLevel> threats = new HashMap<>();
    private final Map<UUID, Double> awareness = new HashMap<>();
    private final Map<UUID, Vec3> positions = new HashMap<>();
    private final Map<UUID, EntityRef> entities = new HashMap<>();
    private final Map<UUID, Integer> runtimeEntityIds = new HashMap<>();
    private boolean canDetect;

    private boolean canDetect() {
      return canDetect;
    }

    private void add(EntityRef entity, Observation observation) {
      if (entity == null || observation.at() == null) {
        return;
      }
      UUID id = entity.uuid();
      if (observation.aware() > 0D) {
        awareness.merge(id, observation.aware(), Math::max);
        positions.put(id, observation.at());
      }
      ThreatLevel level = observation.level();
      if (level == ThreatLevel.NONE) {
        return;
      }

      entities.put(id, entity);
      runtimeEntityIds.put(id, entity.entityId());
      ThreatLevel existing = threats.get(id);
      if (existing == null || level.ordinal() > existing.ordinal()) {
        threats.put(id, level);
      }

      if (level == ThreatLevel.CAN_DETECT) {
        canDetect = true;
      }
    }
  }
}

final class StealthGlowKey {
  private final UUID viewerId;
  private final int runtimeEntityId;

  StealthGlowKey(UUID viewerId, int runtimeEntityId) {
    this.viewerId = viewerId;
    this.runtimeEntityId = runtimeEntityId;
  }

  @Override
  public boolean equals(Object other) {
    if (this == other) {
      return true;
    }
    if (!(other instanceof StealthGlowKey key)) {
      return false;
    }
    return viewerId.equals(key.viewerId) && runtimeEntityId == key.runtimeEntityId;
  }

  @Override
  public int hashCode() {
    return (31 * viewerId.hashCode()) + runtimeEntityId;
  }
}

final class StealthCoalescingQueue<T> {
  private final int capacity;
  private final Map<StealthGlowKey, T> pending = new HashMap<>();
  private final ArrayDeque<StealthGlowKey> order = new ArrayDeque<>();

  StealthCoalescingQueue(int capacity) {
    this.capacity = Math.max(1, capacity);
  }

  synchronized boolean offer(StealthGlowKey key, T operation) {
    if (pending.containsKey(key)) {
      pending.put(key, operation);
      return true;
    }
    if (pending.size() >= capacity) {
      return false;
    }
    pending.put(key, operation);
    order.addLast(key);
    return true;
  }

  synchronized List<T> take(int limit) {
    int safeLimit = Math.max(0, limit);
    List<T> operations = new ArrayList<>(Math.min(safeLimit, order.size()));
    while (operations.size() < safeLimit) {
      StealthGlowKey key = order.pollFirst();
      if (key == null) {
        break;
      }
      T operation = pending.remove(key);
      if (operation != null) {
        operations.add(operation);
      }
    }
    return operations;
  }

  synchronized void clear() {
    pending.clear();
    order.clear();
  }

  synchronized int size() {
    return pending.size();
  }
}

final class StealthSessionCoordinator<T> {
  private final int capacity;
  private final Map<UUID, SessionSlot<T>> sessions = new ConcurrentHashMap<>();
  private final Map<UUID, SessionSlot<T>> refreshOrder = new LinkedHashMap<>();
  private final Map<UUID, SessionSlot<T>> scanOrder = new LinkedHashMap<>();

  StealthSessionCoordinator(int capacity) {
    this.capacity = Math.max(1, capacity);
  }

  synchronized boolean admit(UUID playerId, T session) {
    if (sessions.containsKey(playerId) || sessions.size() >= capacity) {
      return false;
    }
    SessionSlot<T> slot = new SessionSlot<>(playerId, session);
    sessions.put(playerId, slot);
    refreshOrder.put(playerId, slot);
    return true;
  }

  T get(UUID playerId) {
    SessionSlot<T> slot = sessions.get(playerId);
    return slot == null ? null : slot.session;
  }

  boolean contains(UUID playerId) {
    return sessions.containsKey(playerId);
  }

  boolean isCurrent(UUID playerId, T session) {
    SessionSlot<T> slot = sessions.get(playerId);
    return slot != null && slot.session == session;
  }

  synchronized boolean enqueueScan(UUID playerId, T session) {
    SessionSlot<T> slot = sessions.get(playerId);
    if (slot == null || slot.session != session || scanOrder.containsKey(playerId)) {
      return false;
    }
    scanOrder.put(playerId, slot);
    return true;
  }

  synchronized List<T> takeRefreshes(int limit) {
    int count = Math.min(Math.max(0, limit), refreshOrder.size());
    List<T> selected = new ArrayList<>(count);
    List<SessionSlot<T>> rotated = new ArrayList<>(count);
    Iterator<Map.Entry<UUID, SessionSlot<T>>> iterator = refreshOrder.entrySet().iterator();
    while (iterator.hasNext() && selected.size() < count) {
      SessionSlot<T> slot = iterator.next().getValue();
      iterator.remove();
      selected.add(slot.session);
      rotated.add(slot);
    }
    for (SessionSlot<T> slot : rotated) {
      refreshOrder.put(slot.playerId, slot);
    }
    return selected;
  }

  synchronized List<T> takeScans(int limit) {
    int safeLimit = Math.max(0, limit);
    List<T> selected = new ArrayList<>(Math.min(safeLimit, scanOrder.size()));
    Iterator<Map.Entry<UUID, SessionSlot<T>>> iterator = scanOrder.entrySet().iterator();
    while (iterator.hasNext() && selected.size() < safeLimit) {
      SessionSlot<T> slot = iterator.next().getValue();
      iterator.remove();
      selected.add(slot.session);
    }
    return selected;
  }

  synchronized T remove(UUID playerId) {
    SessionSlot<T> removed = sessions.remove(playerId);
    if (removed == null) {
      return null;
    }
    refreshOrder.remove(playerId);
    scanOrder.remove(playerId);
    return removed.session;
  }

  synchronized boolean remove(UUID playerId, T session) {
    SessionSlot<T> slot = sessions.get(playerId);
    if (slot == null || slot.session != session) {
      return false;
    }
    remove(playerId);
    return true;
  }

  synchronized List<T> clear() {
    List<T> removed = new ArrayList<>(sessions.size());
    for (SessionSlot<T> slot : sessions.values()) {
      removed.add(slot.session);
    }
    sessions.clear();
    refreshOrder.clear();
    scanOrder.clear();
    return removed;
  }

  int activeCount() {
    return sessions.size();
  }

  private static final class SessionSlot<T> {
    private final UUID playerId;
    private final T session;

    private SessionSlot(UUID playerId, T session) {
      this.playerId = playerId;
      this.session = session;
    }
  }
}

final class StealthCapacityGate {
  private final int capacity;
  private final AtomicInteger active = new AtomicInteger();

  StealthCapacityGate(int capacity) {
    this.capacity = Math.max(1, capacity);
  }

  boolean tryAcquire() {
    while (true) {
      int current = active.get();
      if (current >= capacity) {
        return false;
      }
      if (active.compareAndSet(current, current + 1)) {
        return true;
      }
    }
  }

  void release() {
    active.updateAndGet(current -> Math.max(0, current - 1));
  }

  void reset() {
    active.set(0);
  }

  int activeCount() {
    return active.get();
  }
}

final class StealthWindowBudget {
  private final int maxScans;
  private final int maxCandidateHandoffs;
  private final int maxGlowOperations;
  private final long windowNanos;
  private final LongSupplier clock;
  private long windowStart;
  private int scans;
  private int candidateHandoffs;
  private int glowOperations;

  StealthWindowBudget(int maxScans, int maxCandidateHandoffs, int maxGlowOperations, long windowNanos) {
    this(maxScans, maxCandidateHandoffs, maxGlowOperations, windowNanos, System::nanoTime);
  }

  StealthWindowBudget(int maxScans, int maxCandidateHandoffs, int maxGlowOperations, long windowNanos,
                         LongSupplier clock) {
    this.maxScans = Math.max(1, maxScans);
    this.maxCandidateHandoffs = Math.max(1, maxCandidateHandoffs);
    this.maxGlowOperations = Math.max(1, maxGlowOperations);
    this.windowNanos = Math.max(1L, windowNanos);
    this.clock = clock;
    windowStart = clock.getAsLong();
  }

  synchronized boolean tryScanStart(long now) {
    resetWindow(now);
    if (scans >= maxScans) {
      return false;
    }
    scans++;
    return true;
  }

  synchronized boolean tryGlowOperation(long now) {
    resetWindow(now);
    if (glowOperations >= maxGlowOperations) {
      return false;
    }
    glowOperations++;
    return true;
  }

  synchronized boolean tryCandidateHandoff(long now) {
    resetWindow(now);
    if (candidateHandoffs >= maxCandidateHandoffs) {
      return false;
    }
    candidateHandoffs++;
    return true;
  }

  private void resetWindow(long now) {
    if (now >= windowStart && now - windowStart < windowNanos) {
      return;
    }
    windowStart = now;
    scans = 0;
    candidateHandoffs = 0;
    glowOperations = 0;
  }
}
