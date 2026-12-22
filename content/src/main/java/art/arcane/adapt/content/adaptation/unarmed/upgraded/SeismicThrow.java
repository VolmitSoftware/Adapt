package art.arcane.adapt.content.adaptation.unarmed.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedGrab;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHands;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPreferences;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedShockwave;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedShockwaveClap;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Grapple and Shockwave Clap fused: a grabbed target is hurled as with Grapple, and where it lands it releases a
 * shockwave that damages and knocks back everything around it. The clap itself does not survive, so its usage is not shown.
 */
public class SeismicThrow extends SkillUpgrade<SeismicThrow.Config> {
  public static final Id ID = Id.adapt("unarmed/upgrade/seismic_throw");

  private static final Set<ThrowListener> THROW_LISTENERS = ConcurrentHashMap.newKeySet();
  private static final Set<GrabListener> GRAB_LISTENERS = ConcurrentHashMap.newKeySet();
  private static final Set<HurlListener> HURL_LISTENERS = ConcurrentHashMap.newKeySet();
  private static final Map<Id, BiConsumer<PlayerRef, LivingRef>> LANDED_LISTENERS = new ConcurrentHashMap<>();
  public final UnarmedGrab grab = new UnarmedGrab(this, playerState(), playerState(), cooldowns(),
      () -> getConfig().grabTimeoutMillis, this::getThrow, this::hurled, this::impacted);

  /** Grab, carry and landing of a Seismic Throw, on the holder's thread. */
  public interface ThrowListener {
    default void grabbed(PlayerRef p, LivingRef held) {
    }

    /** Each tick a grab without a real hold carries the creature. */
    default void holding(PlayerRef p, LivingRef held) {
    }

    /** The thrown creature came down at {@code at}, before its shockwave. */
    default void landed(PlayerRef p, LivingRef thrown, Loc at) {
    }

    /** The landing shockwave settled at {@code at} with the creatures it pushed; not told when it pushed none. */
    default void landed(PlayerRef p, LivingRef thrown, Loc at, List<LivingRef> hit) {
    }
  }

  /** Grab start, and its end by throw, release or timeout. */
  public interface GrabListener {
    void grabbed(PlayerRef p, LivingRef target);

    void released(PlayerRef p, LivingRef target, boolean thrown);
  }

  /** Told just before a carried creature is launched with {@code velocity}; the listener may move it first. */
  @FunctionalInterface
  public interface HurlListener {
    void hurling(PlayerRef p, LivingRef target, Vec3 velocity);
  }

  {
    grab.watch(new UnarmedGrab.Watcher() {
      @Override
      public void grabbed(PlayerRef p, LivingRef target) {
        for (ThrowListener listener : THROW_LISTENERS) {
          listener.grabbed(p, target);
        }
        for (GrabListener listener : GRAB_LISTENERS) {
          listener.grabbed(p, target);
        }
      }

      @Override
      public void holding(PlayerRef p, LivingRef target) {
        for (ThrowListener listener : THROW_LISTENERS) {
          listener.holding(p, target);
        }
      }

      @Override
      public void hurling(PlayerRef p, LivingRef target, Vec3 velocity) {
        for (HurlListener listener : HURL_LISTENERS) {
          listener.hurling(p, target, velocity);
        }
      }

      @Override
      public void released(PlayerRef p, LivingRef target, boolean thrown) {
        for (GrabListener listener : GRAB_LISTENERS) {
          listener.released(p, target, thrown);
        }
      }
    });
  }

  public SeismicThrow() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("piston"));
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    grab.forget(player.player());
  }

  @Override
  public boolean showsUsageOf(Adaptation<?> original) {
    return !original.getId().equals(UnarmedShockwaveClap.ID);
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, UnarmedPreferences.TARGETS, UnarmedPreferences.RELEASE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getForce(level), 1), 1);
    statLore(v, Format.f(getWaveRange(level), 1), 2);
    statLore(v, Format.f(getWaveDamage(level), 1), 4);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration((double) getCooldownMillis(level), 1), 3);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void guardCarrier(EntityDamageByEntityEvent event) {
    grab.guardCarrier(event);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }

    PlayerRef p = attack.attacker();
    if (!UnarmedHands.bare(p) || finisher(p, e)) {
      return;
    }

    grab.strike(p, attack.target(), attack.level());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking()) {
      grab.unsneak(e.player());
    }
  }

  private boolean finisher(PlayerRef p, EntityDamageByEntityEvent e) {
    for (Adaptation<?> upgrade : getSkill().getUpgrades()) {
      if (upgrade instanceof UnbrokenCombo combo && combo.finished(p, e)) {
        return true;
      }
    }
    return false;
  }

  @Override
  protected void onRuntimeActivated() {
    grab.open();
  }

  @Override
  public void unregister() {
    grab.close();
    super.unregister();
  }

  private void hurled(PlayerRef player, LivingRef target) {
    addStat(player, "unarmed.seismic-throw.throws", 1);
    int level = getActiveLevel(player);
    if (level > 0 && !HoldPort.current().available()) {
      UnarmedGrab.followLanding(target, getConfig().maxFlightTicks, () -> land(player, target, level));
    }
  }

  /** The real landing of a held and thrown creature. */
  private void impacted(HoldImpact impact) {
    if (!(impact.hold().holder() instanceof PlayerRef player) || !(impact.thrown() instanceof LivingRef target)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level > 0) {
      AdaptApi.scheduler().runEntity(target, () -> land(player, target, level));
    }
  }

  private void land(PlayerRef player, LivingRef target, int level) {
    Loc origin = target.location();
    for (ThrowListener listener : THROW_LISTENERS) {
      listener.landed(player, target, origin);
    }
    for (BiConsumer<PlayerRef, LivingRef> listener : LANDED_LISTENERS.values()) {
      listener.accept(player, target);
    }
    UnarmedGrab.landed(player, target);
    release(player, target, origin, level, 1D, Set.of(player.uuid(), target.uuid()));
    AdaptApi.scheduler().runEntity(player, () -> cue(player, MutationCue.FIGHT));
  }

  private void release(PlayerRef player, @Nullable LivingRef thrown, Loc origin, int level, double scale, Set<UUID> spared) {
    int candidateLimit = UnarmedShockwave.candidateLimit(getConfig().maxCandidatesPerActivation);
    wave(thrown, origin).release(new UnarmedShockwave.Wave(player, origin, Vec3.ZERO, getWaveRange(level) * scale,
        getWaveForce(level), getConfig().waveUpwardForce, getWaveDamage(level) * scale, UnarmedShockwave.FULL_CIRCLE,
        candidateLimit, UnarmedShockwave.affectedLimit(getConfig().maxAffectedPerActivation, candidateLimit),
        UnarmedShockwave.targetFxLimit(getConfig().maxTargetFxPerActivation), spared));
  }

  private UnarmedShockwave wave(@Nullable LivingRef thrown, Loc origin) {
    return new UnarmedShockwave(this, (PlayerRef player, List<LivingRef> hits) -> {
      xpOnMobs(player, hits, getConfig().xpPerTargetHit);
      addStat(player, "unarmed.seismic-throw.mobs-shaken", hits.size());
      UnarmedHolds.shoved(player, hits);
      if (thrown != null) {
        for (ThrowListener listener : THROW_LISTENERS) {
          listener.landed(player, thrown, origin, hits);
        }
      }
    });
  }

  /**
   * The landing shockwave at {@code at} at the player's level, radius and damage times {@code scale}, sparing the
   * player and {@code skip}; nothing without this upgrade. Call it on the thread that owns {@code at}.
   */
  public void shockwave(PlayerRef player, Loc at, double scale, Set<UUID> skip) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    Set<UUID> spared = new HashSet<>(skip);
    spared.add(player.uuid());
    release(player, null, at, level, scale, Set.copyOf(spared));
  }

  /** The landing shockwave around {@code target} at {@code level}, radius and damage times {@code scale}. */
  public void shockwaveAt(PlayerRef player, LivingRef target, int level, double scale) {
    if (level > 0) {
      release(player, null, target.location(), level, scale, Set.of(player.uuid(), target.uuid()));
    }
  }

  /** The creature the player holds in this upgrade's grab, or null. */
  public @Nullable LivingRef held(UUID player) {
    return grab.held(player);
  }

  /**
   * Starts the hold on {@code target} for at most {@code holdTicks}, released by the next bare-hand hit or letting go
   * of sneak, under every grab rule but the trigger; false without this upgrade.
   */
  public boolean grab(PlayerRef player, LivingRef target, int holdTicks) {
    return grab.grab(player, target, getActiveLevel(player), holdTicks * 50L);
  }

  /** Throws {@code target} with {@code force} under the throw's checks and costs; false when it did not start. */
  public boolean hurl(PlayerRef player, LivingRef target, double force) {
    return grab.hurl(player, target, force);
  }

  public static Subscription onThrow(ThrowListener listener) {
    THROW_LISTENERS.add(listener);
    return () -> THROW_LISTENERS.remove(listener);
  }

  public static Subscription onGrab(GrabListener listener) {
    GRAB_LISTENERS.add(listener);
    return () -> GRAB_LISTENERS.remove(listener);
  }

  public static Subscription onHurl(HurlListener listener) {
    HURL_LISTENERS.add(listener);
    return () -> HURL_LISTENERS.remove(listener);
  }

  /** Told when a thrown creature lands; the same source again replaces the listener. */
  public static void onLanded(Id source, BiConsumer<PlayerRef, LivingRef> landed) {
    LANDED_LISTENERS.put(source, landed);
  }

  private UnarmedGrab.Throw getThrow(int level) {
    return new UnarmedGrab.Throw(getForce(level), getConfig().upwardBoost, getConfig().maxHurlRange,
        getCooldownMillis(level), getConfig().exhaustionPerThrow,
        getConfig().maxHoldMassBase + (level * getConfig().maxHoldMassPerLevel));
  }

  public double getForce(int level) {
    return getConfig().forceBase + (level * getConfig().forcePerLevel);
  }

  double getWaveRange(int level) {
    return getConfig().waveRangeBase + (level * getConfig().waveRangePerLevel);
  }

  double getWaveForce(int level) {
    return getConfig().waveForceBase + (level * getConfig().waveForcePerLevel);
  }

  double getWaveDamage(int level) {
    return getConfig().waveDamageBase + (level * getConfig().waveDamagePerLevel);
  }

  long getCooldownMillis(int level) {
    return (long) Math.max(1000D, getConfig().cooldownMillisBase - (level * getConfig().cooldownMillisPerLevel));
  }

  @ConfigDescription("A thrown enemy lands with a shockwave.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Hurl force before level scaling.", impact = "Higher values throw grabbed targets further.")
    double forceBase = 1.3;
    @ConfigDoc(value = "Hurl force added per level.", impact = "Higher values throw further at higher levels.")
    double forcePerLevel = 0.3;
    @ConfigDoc(value = "Upward part of the hurl.", impact = "Higher values arc thrown targets higher, so they land harder and later.")
    double upwardBoost = 0.6;
    @ConfigDoc(value = "Farthest a grabbed target can be from you when hurled, in blocks.", impact = "Higher values let the grab hold over larger gaps.")
    double maxHurlRange = 6;
    @ConfigDoc(value = "Time before an unused grab expires, in milliseconds.", impact = "Higher values keep the grab ready longer.")
    long grabTimeoutMillis = 5000;
    @ConfigDoc(value = "Cooldown before level scaling, in milliseconds.", impact = "Higher values make throws rarer.")
    double cooldownMillisBase = 9000;
    @ConfigDoc(value = "Cooldown removed per level, in milliseconds.", impact = "Higher values make higher levels throw more often.")
    double cooldownMillisPerLevel = 1500;
    @ConfigDoc(value = "Exhaustion added per throw.", impact = "Higher values drain food faster; 0 removes the cost.")
    double exhaustionPerThrow = 2.0;
    @ConfigDoc(value = "Longest a thrown target is followed for its landing, in ticks.", impact = "Higher values catch landings after longer flights.")
    int maxFlightTicks = 60;
    @ConfigDoc(value = "Shockwave radius before level scaling, in blocks.", impact = "Higher values reach more targets around the landing.")
    double waveRangeBase = 3.0;
    @ConfigDoc(value = "Shockwave radius added per level, in blocks.", impact = "Higher values widen the shockwave at higher levels.")
    double waveRangePerLevel = 0.75;
    @ConfigDoc(value = "Shockwave knockback before level scaling.", impact = "Higher values push targets further.")
    double waveForceBase = 0.8;
    @ConfigDoc(value = "Shockwave knockback added per level.", impact = "Higher values push further at higher levels.")
    double waveForcePerLevel = 0.2;
    @ConfigDoc(value = "Upward part of the shockwave knockback.", impact = "Higher values pop targets into the air.")
    double waveUpwardForce = 0.35;
    @ConfigDoc(value = "Shockwave damage before level scaling.", impact = "Higher values hurt everything around the landing more.")
    double waveDamageBase = 2;
    @ConfigDoc(value = "Shockwave damage added per level.", impact = "Higher values reward higher levels more.")
    double waveDamagePerLevel = 1.5;
    @ConfigDoc(value = "Most nearby living targets one shockwave inspects.", impact = "Lower values reduce work in crowds; clamped to 32.")
    int maxCandidatesPerActivation = 16;
    @ConfigDoc(value = "Most targets one shockwave pushes.", impact = "Lower values cap the effect in crowds; clamped to 16.")
    int maxAffectedPerActivation = 12;
    @ConfigDoc(value = "Most pushed targets that get their own cloud effect.", impact = "Lower values reduce particles; clamped to 12.")
    int maxTargetFxPerActivation = 8;
    @ConfigDoc(value = "Skill XP for each target the shockwave pushes.", impact = "Higher values reward throwing into groups.")
    double xpPerTargetHit = 10;
    @ConfigDoc(value = "Heaviest creature a real hold can lift before level scaling, where holds exist.", impact = "Higher values let low levels hold bigger creatures.")
    double maxHoldMassBase = 40;
    @ConfigDoc(value = "Holdable mass added per level, where holds exist.", impact = "Higher values let high levels hold bigger creatures.")
    double maxHoldMassPerLevel = 25;
  }
}
