package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

public class KineticsWindburst extends SimpleAdaptation<KineticsWindburst.Config> {
  public static final Id ID = Id.adapt("kinetics/windburst");
  public static final PlayerPreference<CommonPreferences.Toggle> HOSTILES = CommonPreferences.toggle("hostiles", Text.key("adapt.kineticswindburst.preferences.preference_hostiles"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK = CommonPreferences.toggle("sneak", Text.key("adapt.kineticswindburst.preferences.preference_sneak"), CommonPreferences.Toggle.OFF);

  private static final String SLOT_BRACE = "brace";
  private static final int BRACE_TICKS = 20;
  private static final int MAX_BURST_TARGETS = 16;
  private static final Map<Id, BiConsumer<PlayerRef, List<LivingRef>>> SHOCKWAVE_LISTENERS = new ConcurrentHashMap<>();

  private final Cooldowns cooldowns = cooldowns();
  private final KineticsShockwave shockwave = new KineticsShockwave(this);

  public KineticsWindburst() {
    super(ID);
    needs(PlatformNeed.item("mace"));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("wind_charge"));
    setInterval(9999);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    AdaptAttributeService.get().removeAll(player.player(), getId().toString());
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, HOSTILES, SNEAK);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getRadius(level), 1), 1);
    statLore(v, Format.f(getForce(level), 2), 2);
    statLore(v, Format.f(getMinFallDistance(level), 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (!smashLands(e.originalResult(), e.result())) {
      return;
    }

    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    KineticsShockwave.smashed(e, p);
    int level = getActiveLevel(p);
    if (!releases(p, level)) {
      return;
    }

    UUID id = p.uuid();

    cooldowns.mark(id, getConfig().cooldownMs);
    double radius = getRadius(level);
    double force = getForce(level);
    Loc origin = p.location();
    double damage = masterworked(p) ? getMasterworkDamage(level) : 0D;
    KineticsWindburst.burstFx(this, p, origin, radius);
    shockwave.applyWave(new KineticsShockwave.Wave(p, origin, radius, force, damage, preferenceEnabled(p, HOSTILES),
        (LivingRef target) -> { }), new KineticsShockwave.Shaping() {
          @Override
          public long smashId() {
            return e.dispatchId();
          }
        }, SHOCKWAVE_LISTENERS.isEmpty() ? null : (List<LivingRef> thrown) -> announce(p, thrown));

    if (p.hasAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE)) {
      AdaptAttributeService.get().applyTimed(p, getId().toString(), SLOT_BRACE, Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, 1.0D, AttributeOperation.ADD_VALUE, BRACE_TICKS);
    }

    xp(p, origin, getConfig().xpPerBurst, "kinetics:windburst");
    addStat(p, "kinetics.windburst.bursts", 1);
  }

  private boolean releases(PlayerRef p, int level) {
    return level > 0 && (!preferenceEnabled(p, SNEAK) || p.isSneaking())
        && burstReady(p.fallDistance(), getMinFallDistance(level))
        && cooldowns.isReady(p.uuid(), getConfig().cooldownMs);
  }

  private static void announce(PlayerRef p, List<LivingRef> thrown) {
    if (thrown.isEmpty()) {
      return;
    }
    AdaptApi.scheduler().runEntity(p, () -> {
      for (BiConsumer<PlayerRef, List<LivingRef>> listener : SHOCKWAVE_LISTENERS.values()) {
        listener.accept(p, thrown);
      }
    });
  }

  /** Tells {@code listener} which creatures each Windburst smash shockwave threw, on the smasher's thread. */
  public static void onShockwave(Id key, BiConsumer<PlayerRef, List<LivingRef>> listener) {
    SHOCKWAVE_LISTENERS.put(key, listener);
  }

  private static @Nullable KineticsWindburst instance() {
    return AdaptApi.isRunning() && AdaptApi.content().adaptation(ID).orElse(null) instanceof KineticsWindburst windburst
        ? windburst : null;
  }

  /**
   * The radius the player's smash reaches now: Comet's shockwave (with the Titan bonus) when it releases, else
   * Windburst's, else 0.
   */
  public static double smashRadius(PlayerRef player) {
    KineticsWindburst windburst = instance();
    if (windburst == null) {
      return 0D;
    }
    if (windburst.getSkill() != null) {
      for (Adaptation<?> upgrade : windburst.getSkill().getUpgrades()) {
        if (upgrade instanceof Comet comet) {
          double radius = comet.smashRadius(player);
          if (radius > 0D) {
            return radius;
          }
        }
      }
    }
    int level = windburst.getActiveLevel(player);
    return windburst.releases(player, level) ? windburst.getRadius(level) : 0D;
  }

  /**
   * Windburst's push on one creature away from {@code source}: never the source, its pets, protected creatures or
   * anything it may not damage. False when refused.
   */
  public static boolean push(PlayerRef source, LivingRef target, double force) {
    KineticsWindburst windburst = instance();
    if (windburst == null || !windburst.mayThrow(source, target) || !source.location().sameWorld(target.location())) {
      return false;
    }
    Vec3 away = target.location().position().subtract(source.location().position());
    windburst.throwAway(source, target, away, force);
    return true;
  }

  /**
   * Windburst's throw as a callable: up to {@code maxTargets} hostiles within {@code radius} of {@code origin}, players
   * only where {@code owner} may damage them, nearest first; no block changes. Returns how many were thrown.
   */
  public static int burst(Adaptation<?> owner, PlayerRef p, Loc origin, double radius, double strength, int maxTargets) {
    KineticsWindburst windburst = instance();
    if (windburst == null || radius <= 0D || maxTargets <= 0) {
      return 0;
    }
    List<LivingRef> targets = new ArrayList<>();
    double radiusSquared = radius * radius;
    for (EntityRef entity : origin.world().entitiesIn(Box.around(origin.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      boolean kind = living instanceof PlayerRef || living.has(EntityTrait.MONSTER);
      if (kind && living.location().distanceSquared(origin) <= radiusSquared && windburst.mayThrow(p, living)
          && owner.canDamageTarget(p, living)) {
        targets.add(living);
      }
    }
    targets.sort(Comparator.comparingDouble((LivingRef living) -> living.location().distanceSquared(origin)));
    int thrown = Math.min(targets.size(), Math.min(maxTargets, MAX_BURST_TARGETS));
    if (thrown <= 0) {
      return 0;
    }
    burstFx(owner, p, origin, radius);
    for (int i = 0; i < thrown; i++) {
      LivingRef target = targets.get(i);
      windburst.throwAway(p, target, target.location().position().subtract(origin.position()), strength);
    }
    return thrown;
  }

  /** Windburst's area knockback at {@code at} at {@code level}, without the self launch; false below level 1. */
  public boolean burstAt(PlayerRef player, Loc at, int level) {
    if (level <= 0) {
      return false;
    }
    shockwave.release(new KineticsShockwave.Wave(player, at, getRadius(level), getForce(level), 0D,
        preferenceEnabled(player, HOSTILES), (LivingRef target) -> { }));
    return true;
  }

  private boolean mayThrow(PlayerRef source, LivingRef target) {
    return !target.uuid().equals(source.uuid()) && target.isValid() && !target.isDead()
        && !(target instanceof PlayerRef player && player.gameMode() == GameMode.SPECTATOR)
        && !source.uuid().equals(target.tameOwner()) && !isProtectedFriendly(source, target)
        && canDamageTarget(source, target);
  }

  private void throwAway(PlayerRef source, LivingRef target, Vec3 away, double force) {
    Vec3 direction = away.lengthSquared() < 1.0E-6D ? new Vec3(0D, 1D, 0D) : away.normalize();
    Vec3 push = direction.multiply(Math.max(0D, force));
    KineticsShockwave.recordThrow(target.uuid(), source.uuid());
    AdaptApi.scheduler().runEntity(target, () -> {
      if (isRuntimeRegistered() && target.isValid() && !target.isDead()) {
        target.setVelocity(target.velocity().multiply(0.2D).add(push));
        impactFx(this, source, target.location().add(0D, 1D, 0D));
      }
    });
  }

  public static boolean burstReady(double fallDistance, double minFallDistance) {
    return fallDistance >= minFallDistance;
  }

  public static boolean smashLands(boolean originalResult, UseResult result) {
    return result == UseResult.ALLOW || (result == UseResult.DEFAULT && originalResult);
  }

  public static double minFallDistance(double base, double factor, double levelPercent) {
    double distance = base + (levelPercent * factor);
    if (Double.isNaN(distance)) {
      return 0D;
    }
    return Math.max(0D, distance);
  }

  double getRadius(int level) {
    return getConfig().radiusBase + (getLevelPercent(level) * getConfig().radiusFactor);
  }

  public double getForce(int level) {
    return getConfig().forceBase + (getLevelPercent(level) * getConfig().forceFactor);
  }

  private double getMasterworkDamage(int level) {
    return getConfig().masterworkDamageBase + (getLevelPercent(level) * getConfig().masterworkDamageFactor);
  }

  private double getMinFallDistance(int level) {
    return minFallDistance(getConfig().minFallDistanceBase, getConfig().minFallDistanceFactor,
        Math.min(1D, getLevelPercent(level)));
  }

  public static void impactFx(Adaptation<?> owner, PlayerRef p, Loc at) {
    Fx.cue(owner, at, FxCue.of(KineticsMotionIds.CUE_IMPACT), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.CLOUD, 3, 0, 0, 0, 0.15D, 0.03D));
  }

  static void burstFx(Adaptation<?> owner, PlayerRef p, Loc origin, double radius) {
    if (ShockPort.current().shock(origin, new ShockSpec(radius, 1.0D, Math.max(4, (int) Math.round(radius * 2.0D)), p))) {
      Fx.cue(owner, origin, new FxCue(KineticsMotionIds.CUE_WINDBURST, FxArgs.builder().number("radius", radius).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
      return;
    }
    Fx.now(owner, origin, FxPriority.COMBAT, FxKind.AESTHETIC, p)
        .particle(Particles.GUST, 1, 0, 0, 0, 0.1D, 0.02D)
        .chord(Sounds.ENTITY_WIND_CHARGE_WIND_BURST, 0.9F, 0.8F, Sounds.ENTITY_GENERIC_EXPLODE, 0.4F, 0.6F);
    Looks.wave(owner, origin, 0.4D, 0.4D + radius, 7, null, FxKind.FUNCTIONAL, p);
  }

  @ConfigDescription("Heavy smashes erupt in a radial shockwave that hurls nearby enemies away.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base shockwave radius in blocks at level 1.", impact = "Higher values let the burst reach more distant enemies.")
    double radiusBase = 2.5;
    @ConfigDoc(value = "Additional shockwave radius granted at max level.", impact = "Higher values extend the burst reach as levels increase.")
    double radiusFactor = 2.5;
    @ConfigDoc(value = "Base knockback force at level 1.", impact = "Higher values hurl enemies further from the smash point.")
    double forceBase = 0.6;
    @ConfigDoc(value = "Additional knockback force granted at max level.", impact = "Higher values hurl enemies further as levels increase.")
    double forceFactor = 0.8;
    @ConfigDoc(value = "Base fall distance in blocks required to trigger a burst at level 1.", impact = "Higher values demand higher drops before smashes burst.")
    double minFallDistanceBase = 3;
    @ConfigDoc(value = "Fall distance requirement change applied at max level.", impact = "Negative values make bursts easier to trigger as levels increase.")
    double minFallDistanceFactor = -1;
    @ConfigDoc(value = "Cooldown in milliseconds between bursts.", impact = "Higher values make bursts available less often.")
    long cooldownMs = 4000;
    @ConfigDoc(value = "XP granted per triggered burst.", impact = "Higher values speed up kinetics skill progression from bursts.")
    double xpPerBurst = 8;
    @ConfigDoc(value = "Masterwork: damage the shockwave deals to each mob it throws at level 1.", impact = "Higher values make bursts hurt more.")
    double masterworkDamageBase = 2;
    @ConfigDoc(value = "Masterwork: additional shockwave damage at max level.", impact = "Higher values make max-level bursts hurt more.")
    double masterworkDamageFactor = 4;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }
}
