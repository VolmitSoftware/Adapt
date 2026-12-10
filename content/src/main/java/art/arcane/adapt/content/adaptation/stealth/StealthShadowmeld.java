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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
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

import java.util.function.Supplier;
public class StealthShadowmeld extends SimpleAdaptation<StealthShadowmeld.Config> {
  public static final Id ID = Id.adapt("stealth/shadowmeld");
  public static final PlayerPreference<Gesture> GESTURE = PlayerPreference.of("gesture", Gesture.class, Gesture.AUTOMATIC, List.of(
          new PlayerPreference.Choice<>(Gesture.AUTOMATIC, Text.key("adapt.stealthshadowmeld.preferences.preference_gesture_automatic"), Id.minecraft("leather_boots"), 1),
          new PlayerPreference.Choice<>(Gesture.DOUBLE, Text.key("adapt.stealthshadowmeld.preferences.preference_gesture_double"), Id.minecraft("rabbit_foot"), 1))).labelled(Text.key("adapt.stealthshadowmeld.preferences.preference_gesture"));

  private final Map<UUID, Long> lastArmPress = playerState();
  private final Cooldowns meldXp = cooldowns();
  private static final Set<UUID> MELDED = ConcurrentHashMap.newKeySet();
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
      endSession(coordinator.get(player.uuid()), true);
      return;
    }
    if (preference(player, GESTURE) == Gesture.DOUBLE) {
      long now = System.currentTimeMillis();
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
    resetSession(e.player(), true);
  }

  @Override
  public void onTick() {
    List<PlayerProfile> candidates = learnedCandidates(System.currentTimeMillis());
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
    if (!coordinator.isCurrent(session.id, session) || !player.isOnline() || getActiveLevel(player) <= 0
        || !player.isSneaking()) {
      endSession(session, true);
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

    long now = System.currentTimeMillis();
    if (session.eligibleSince == 0L) {
      session.eligibleSince = now;
    }
    if (!session.melded) {
      long delay = getMeldDelay(getActiveLevel(player));
      if (now - session.eligibleSince >= (session.struck ? Nightcloak.delay(this, player, delay) : delay)) {
        enterMeld(session);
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

  private void enterMeld(MeldSession session) {
    PlayerRef player = session.player;
    session.melded = true;
    session.struck = false;
    MELDED.add(session.id);
    HudStatus.toggle(session.id, this, true);
    applyInvisibility(session);
    addStat(player, "stealth.shadowmeld.melds", 1);
    // Pays at most once per level-one meld delay, so re-sneaking for fast melds earns no more than slow ones.
    if (meldXp.isReady(session.id, getConfig().meldDelayStartMillis)) {
      meldXp.mark(session.id);
      xp(player, getConfig().xpOnMeld);
    }
    if (UnarmedFx.registered()) {
      fx(player.location().add(0, 1.0D, 0), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
          .chord(Sounds.BLOCK_SCULK_SENSOR_CLICKING_STOP, 0.5F, 0.6F, Sounds.PARTICLE_SOUL_ESCAPE, 0.4F, 0.7F);
      return;
    }
    cue(player.location().add(0, 1.0D, 0), FxCue.of(StealthDeclarations.cue("veil_enter")), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .burst(Particles.SMOKE, 10, 0.3D)
        .ring(Particles.SQUID_INK, 0.6D, 8, 0.05D)
        .chord(Sounds.BLOCK_SCULK_SENSOR_CLICKING_STOP, 0.5F, 0.6F, Sounds.PARTICLE_SOUL_ESCAPE, 0.4F, 0.7F));
  }

  private void resetSession(PlayerRef player, boolean feedback) {
    MeldSession session = coordinator.get(player.uuid());
    if (session != null) {
      AdaptApi.scheduler().runEntity(player, () -> resetMeld(session, feedback));
    }
  }

  private void resetMeld(MeldSession session, boolean feedback) {
    session.eligibleSince = 0L;
    if (!session.melded) {
      return;
    }
    session.melded = false;
    MELDED.remove(session.id);
    HudStatus.clear(session.id, this, HudGlyph.TOGGLE);
    removeInvisibility(session);
    PlayerRef player = session.player;
    if (feedback && player.isOnline() && UnarmedFx.registered()) {
      fx(player.location().add(0, 1.0D, 0), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
          .sound(Sounds.BLOCK_SCULK_SENSOR_CLICKING, 0.4F, 1.2F);
    } else if (feedback && player.isOnline()) {
      cue(player.location().add(0, 1.0D, 0), FxCue.of(StealthDeclarations.cue("veil_break")), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx
          .burst(Particles.SMOKE, 6, 0.25D)
          .sound(Sounds.BLOCK_SCULK_SENSOR_CLICKING, 0.4F, 1.2F));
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

    private MeldSession(PlayerRef player, UUID id) {
      this.player = player;
      this.id = id;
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
