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
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.UUID;

public class KineticsWindburst extends SimpleAdaptation<KineticsWindburst.Config> {
  public static final Id ID = Id.adapt("kinetics/windburst");
  public static final PlayerPreference<CommonPreferences.Toggle> HOSTILES = CommonPreferences.toggle("hostiles", Text.key("adapt.kineticswindburst.preferences.preference_hostiles"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK = CommonPreferences.toggle("sneak", Text.key("adapt.kineticswindburst.preferences.preference_sneak"), CommonPreferences.Toggle.OFF);

  private static final String SLOT_BRACE = "brace";
  private static final int BRACE_TICKS = 20;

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

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (!smashLands(e.originalResult(), e.result())) {
      return;
    }

    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0 || (preferenceEnabled(p, SNEAK) && !p.isSneaking())) {
      return;
    }

    if (!burstReady(p.fallDistance(), getMinFallDistance(level))) {
      return;
    }

    UUID id = p.uuid();
    if (!cooldowns.isReady(id, getConfig().cooldownMs)) {
      return;
    }

    cooldowns.mark(id, getConfig().cooldownMs);
    double radius = getRadius(level);
    double force = getForce(level);
    Loc origin = p.location();
    double damage = masterworked(p) ? getMasterworkDamage(level) : 0D;
    shockwave.release(new KineticsShockwave.Wave(p, origin, radius, force, damage, preferenceEnabled(p, HOSTILES),
        (LivingRef target) -> { }));

    if (p.hasAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE)) {
      AdaptAttributeService.get().applyTimed(p, getId().toString(), SLOT_BRACE, Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, 1.0D, AttributeOperation.ADD_VALUE, BRACE_TICKS);
    }

    xp(p, origin, getConfig().xpPerBurst, "kinetics:windburst");
    addStat(p, "kinetics.windburst.bursts", 1);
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

  private double getRadius(int level) {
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
