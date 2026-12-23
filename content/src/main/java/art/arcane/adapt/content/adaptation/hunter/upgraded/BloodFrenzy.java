package art.arcane.adapt.content.adaptation.hunter.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.VelocityBurst;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.LingeringSound;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterPreferences;
import art.arcane.adapt.content.adaptation.hunter.HunterSpeedBurst;
import art.arcane.adapt.content.adaptation.hunter.HunterStrengthBuff;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;

/**
 * Adrenaline, Hunter's Strength, Hunter's Speed and Hunter's Regen fused: being struck grants all three buffs at once
 * for a single hunger cost, and the lower your health the stronger and longer they are.
 */
public class BloodFrenzy extends SkillUpgrade<BloodFrenzy.Config> {
  public static final Id ID = Id.adapt("hunter/upgrade/blood_frenzy");

  private static final Rgb FRENZY_RED = new Rgb(170, 20, 20);
  private static final String ATTACK_GRANT_SLOT = "granted-attack";
  private static final List<Consumer<Grant>> FRENZY_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<Cost> COSTS = new CopyOnWriteArrayList<>();
  private static final List<ToDoubleFunction<PlayerRef>> MISSING_SHARES = new CopyOnWriteArrayList<>();
  private final Map<UUID, Long> strengthUntil = playerState();
  private final HunterStrengthBuff strength = new HunterStrengthBuff(this, strengthUntil);
  private final Map<UUID, Live> live = playerState();
  private final Map<UUID, Boolean> rearmed = playerState();
  private final Map<UUID, Timed> attackGrants = playerState();
  private final HunterSpeedBurst speed = new HunterSpeedBurst(this, playerState());
  private final Map<UUID, LingeringSound> lingering = playerState();
  private final Cooldowns fizzleCooldown = cooldowns();

  public BloodFrenzy() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("red_dye"));
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, HunterPreferences.RESERVE);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    if (getActiveLevel(player.player()) <= 0) {
      strength.remove(player.player());
      speed.stop(player.player());
    }
  }

  @Override
  public void unregister() {
    speed.unregister();
    super.unregister();
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getStrengthTicks(level, 1D) * 50L, 1), 1);
    statLore(v, Format.pc(getLowHealthBoost(level), 0), 2);
    statLore(v, Format.duration(getConfig().hungerDurationTicks * level * 50L, 1), 3);
  }

  /** After every handler that may cancel the hit, so a dodged or parried one sets nothing off. */
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || !isAdaptableDamageCause(e) || !HunterStruck.landed(e)) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0 || HunterStruck.suppressed(this, p)) {
      return;
    }

    LivingRef attacker = e instanceof EntityDamageByEntityEvent hit && hit.damager() instanceof LivingRef living
        ? living : null;
    Verdict verdict = verdict(p);
    if (verdict == Verdict.REFUSE || starving(p, level, verdict)) {
      return;
    }
    grant(p, attacker, level, p.health() / p.maxHealth(), 1D, Cause.STRUCK, verdict, 1D);
  }

  /** At an empty food bar Blood Frenzy grants nothing and poisons instead, unless a cost override replaces it. */
  private boolean starving(PlayerRef p, int level, Verdict verdict) {
    if (p.foodLevel() != 0 || verdict == Verdict.REPLACE) {
      return false;
    }
    addPotionStacks(p, HunterStruck.POISON, getConfig().poisonAmplifierBase - level,
        getConfig().poisonDurationTicks, false);
    if (fizzleCooldown.isReady(p.uuid(), 1200L)) {
      fizzleCooldown.mark(p.uuid());
      FxPresets.failFizzle(this, p);
    }
    return true;
  }

  /**
   * The struck grant: buffs scaled by missing health and {@code share}, none refreshed while running. Charges Hunger
   * at {@code hungerFactor} of the normal cost, or the override's cost on a REPLACE verdict.
   */
  private boolean grant(PlayerRef p, @Nullable LivingRef attacker, int level, double healthFraction, double share,
                        Cause cause, Verdict verdict, double hungerFactor) {
    double fraction = healthFraction;
    for (ToDoubleFunction<PlayerRef> missing : MISSING_SHARES) {
      fraction = Math.min(fraction, 1D - Math.max(0D, Math.min(1D, missing.applyAsDouble(p))));
    }
    double scale = getScale(level, fraction) * Math.max(0D, share);
    int strengthTicks = getStrengthTicks(level, scale);
    int speedTicks = scaledTicks(getConfig().speedTicksPerLevel, scale) * level;
    int regenTicks = scaledTicks(getConfig().regenTicksPerLevel, scale) * level;
    double damageBonus = HunterStrengthBuff.strengthDamageBonus(level) * scale;
    boolean strong = strength.apply(p, level, scaledTicks(getConfig().strengthTicksPerLevel, scale), false, damageBonus);
    if (!strong && rearmed.containsKey(p.uuid())
        && strength.renew(p, level, scaledTicks(getConfig().strengthTicksPerLevel, scale), damageBonus)) {
      rearmed.remove(p.uuid());
      strong = true;
    }
    boolean fast = speed.grant(p, level, speedTicks, false, burstProfile());
    boolean healing = HunterStruck.regenerate(this, p, HunterStruck.amplifier(level), regenTicks, false);
    if (!strong && !fast && !healing) {
      return false;
    }

    if (verdict == Verdict.REPLACE) {
      Cost cost = cost(p);
      if (cost != null) {
        cost.fired(p, level);
      }
    } else if (hungerFactor > 0D) {
      addPotionStacks(p, HunterStruck.HUNGER, getConfig().hungerAmplifierBase - level,
          Math.max(1, (int) Math.round(getConfig().hungerDurationTicks * level * hungerFactor)), false);
    }
    addStat(p, "hunter.blood-frenzy.frenzies", 1);
    cue(p, MutationCue.BOON);
    int frenzyTicks = Math.max(strengthTicks, Math.max(speedTicks, regenTicks));
    startLinger(p, frenzyTicks);
    cue(p.eyeLocation().add(0, -0.4D, 0), FxCue.of(HunterFidelity.CUE_FRENZY), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter emitter) -> emitter
        .dustBurst(FRENZY_RED, 10, 0.35D, 1.2F)
        .particle(Particles.HEART, 3, 0, 0.3D, 0, 0.4D, 0));
    long now = System.currentTimeMillis();
    Grant granted = new Grant(p, attacker, level, scale, strong ? damageBonus : 0D, frenzyTicks, cause, now);
    live.put(p.uuid(), new Live(granted, now + frenzyTicks * 50L));
    for (Consumer<Grant> listener : FRENZY_LISTENERS) {
      listener.accept(granted);
    }
    return true;
  }

  /**
   * Runs the struck grant without a damage event, scaled by {@code healthFraction}. With {@code chargeHunger} false
   * there is no Hunger, no empty-bar Poison and no hunger lockout. Whether anything was granted.
   */
  public boolean frenzy(PlayerRef player, double healthFraction, Cause cause, boolean chargeHunger) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return false;
    }
    if (!chargeHunger) {
      return grant(player, null, level, healthFraction, 1D, cause, Verdict.DEFAULT, 0D);
    }
    Verdict verdict = verdict(player);
    if (HunterStruck.suppressed(this, player) || verdict == Verdict.REFUSE || starving(player, level, verdict)) {
      return false;
    }
    return grant(player, null, level, healthFraction, 1D, cause, verdict, 1D);
  }

  /**
   * Starts a frenzy at {@code strength} share of its normal size from the player's real health, when none is running.
   * A {@code proxy} start pays half the Hunger.
   */
  public boolean trigger(PlayerRef player, LivingRef attacker, double strength, boolean proxy) {
    int level = getActiveLevel(player);
    if (level <= 0 || lastGrant(player) != null || HunterStruck.suppressed(this, player)) {
      return false;
    }
    Verdict verdict = verdict(player);
    if (verdict == Verdict.REFUSE || starving(player, level, verdict)) {
      return false;
    }
    return grant(player, attacker, level, player.health() / player.maxHealth(), strength, Cause.TRIGGER, verdict,
        proxy ? 0.5D : 1D);
  }

  /** The latest grant while its longest buff still runs, else null. */
  public @Nullable Grant lastGrant(PlayerRef player) {
    Live current = live.get(player.uuid());
    return current == null || current.until <= System.currentTimeMillis() ? null : current.grant;
  }

  /** When the running frenzy ends, 0 when none runs. */
  public long activeUntil(PlayerRef p) {
    Live current = live.get(p.uuid());
    return current == null || current.until <= System.currentTimeMillis() ? 0L : current.until;
  }

  /** The live attack bonus Blood Frenzy gives the player now. */
  public double bonus(PlayerRef player) {
    long now = System.currentTimeMillis();
    double bonus = 0D;
    Live current = live.get(player.uuid());
    Long strengthEnds = strengthUntil.get(player.uuid());
    if (current != null && strengthEnds != null && strengthEnds > now) {
      bonus += current.grant.damageBonus();
    }
    Timed granted = attackGrants.get(player.uuid());
    if (granted != null && granted.until() > now) {
      bonus += granted.bonus();
    }
    return bonus;
  }

  /**
   * Pushes the running frenzy's end out by {@code millis}, no later than {@code maxMillis} from now, and re-applies its
   * buffs to the new end. No Hunger, no new frenzy. False when none runs or it would not grow.
   */
  public boolean extend(PlayerRef p, long millis, long maxMillis) {
    Live current = live.get(p.uuid());
    long now = System.currentTimeMillis();
    if (current == null || current.until <= now) {
      return false;
    }
    long until = Math.min(current.until + Math.max(0L, millis), now + Math.max(0L, maxMillis));
    if (until <= current.until) {
      return false;
    }
    stretch(p, current, until - current.until);
    return true;
  }

  /** Extends each buff of the running frenzy by {@code ticks} once per frenzy; how many buffs were extended. */
  public int extendOnce(PlayerRef player, int ticks) {
    Live current = live.get(player.uuid());
    if (current == null || current.extended || current.until <= System.currentTimeMillis() || ticks <= 0) {
      return 0;
    }
    current.extended = true;
    return stretch(player, current, ticks * 50L);
  }

  /** Holds the remaining time of every running frenzy buff for {@code millis}; false when none runs. */
  public boolean pause(PlayerRef p, long millis) {
    Live current = live.get(p.uuid());
    if (current == null || current.until <= System.currentTimeMillis() || millis <= 0L) {
      return false;
    }
    return stretch(p, current, millis) > 0;
  }

  /** Grants {@code factor} of Blood Frenzy's attack bonus at the player's level for {@code millis}. */
  public void grantAttack(PlayerRef player, double factor, long millis) {
    int level = getActiveLevel(player);
    long ticks = millis / 50L;
    if (level <= 0 || ticks <= 0L || factor <= 0D) {
      return;
    }
    double bonus = HunterStrengthBuff.strengthDamageBonus(level) * factor;
    AdaptAttributeService.get().applyTimed(player, getId().toString(), ATTACK_GRANT_SLOT, Attributes.ATTACK_DAMAGE,
        bonus, AttributeOperation.ADD_VALUE, ticks);
    attackGrants.put(player.uuid(), new Timed(bonus, System.currentTimeMillis() + millis));
  }

  /** The next struck grant applies the attack bonus even while the last frenzy's is still running; one use. */
  public void rearm(PlayerRef player) {
    rearmed.put(player.uuid(), Boolean.TRUE);
  }

  /** Told once each time a frenzy actually grants. */
  public static Subscription onFrenzy(Consumer<Grant> listener) {
    FRENZY_LISTENERS.add(listener);
    return () -> FRENZY_LISTENERS.remove(listener);
  }

  /** A per-player replacement for the Hunger cost and the empty-bar Poison; the first verdict that is not DEFAULT wins. */
  public static Subscription costOverride(Cost cost) {
    COSTS.add(cost);
    return () -> COSTS.remove(cost);
  }

  /** The frenzy scales by the largest of the missing health share and these providers, still under its own cap. */
  public static Subscription missingShare(ToDoubleFunction<PlayerRef> provider) {
    MISSING_SHARES.add(provider);
    return () -> MISSING_SHARES.remove(provider);
  }

  private static Verdict verdict(PlayerRef player) {
    Cost cost = cost(player);
    return cost == null ? Verdict.DEFAULT : cost.verdict(player);
  }

  private static @Nullable Cost cost(PlayerRef player) {
    for (Cost cost : COSTS) {
      if (cost.verdict(player) != Verdict.DEFAULT) {
        return cost;
      }
    }
    return null;
  }

  /** Moves the frenzy's end and each running buff's end out by {@code millis}; how many buffs were running. */
  private int stretch(PlayerRef p, Live current, long millis) {
    long now = System.currentTimeMillis();
    long extraTicks = Math.max(1L, millis / 50L);
    int stretched = 0;
    Long strengthEnds = strengthUntil.get(p.uuid());
    if (strengthEnds != null && strengthEnds > now && current.grant.damageBonus() > 0D) {
      long ticks = (strengthEnds - now) / 50L + extraTicks;
      AdaptAttributeService.get().applyTimed(p, getId().toString(), "strength", Attributes.ATTACK_DAMAGE,
          current.grant.damageBonus(), AttributeOperation.ADD_VALUE, ticks);
      strengthUntil.put(p.uuid(), strengthEnds + millis);
      HudStatus.duration(p.uuid(), this, now, ticks * 50L);
      stretched++;
    }
    EffectInstance regeneration = p.effect(HunterStruck.REGENERATION);
    if (regeneration != null && regeneration.durationTicks() != EffectInstance.INFINITE) {
      p.removeEffect(HunterStruck.REGENERATION);
      p.addEffect(EffectInstance.of(HunterStruck.REGENERATION, regeneration.durationTicks() + (int) extraTicks,
          regeneration.amplifier()).withParticles(regeneration.particles()));
      stretched++;
    }
    if (speed.grant(p, current.grant.level(), (int) extraTicks, true, burstProfile())) {
      stretched++;
    }
    current.until += millis;
    return stretched;
  }

  /** One frenzy that granted: who, by whom, its level and scale, the attack bonus it gave and its longest buff. */
  public record Grant(PlayerRef player, @Nullable LivingRef attacker, int level, double scale, double damageBonus,
                      int buffTicks, Cause cause, long at) {
    public long until() {
      return at + buffTicks * 50L;
    }
  }

  public enum Cause {
    STRUCK,
    TRIGGER,
    PET,
    ABILITY
  }

  public enum Verdict {
    /** Blood Frenzy's own Hunger and empty-bar Poison apply. */
    DEFAULT,
    /** No grant. */
    REFUSE,
    /** No Hunger and no Poison; {@link Cost#fired} runs after each grant instead. */
    REPLACE
  }

  public interface Cost {
    Verdict verdict(PlayerRef player);

    default void fired(PlayerRef player, int level) {
    }
  }

  private static final class Live {
    private final Grant grant;
    private long until;
    private boolean extended;

    private Live(Grant grant, long until) {
      this.grant = grant;
      this.until = until;
    }
  }

  private record Timed(double bonus, long until) {
  }

  @Handle
  public void on(PlayerDeathEvent e) {
    UUID id = e.player().uuid();
    strength.forget(id);
    live.remove(id);
    rearmed.remove(id);
    attackGrants.remove(id);
    LingeringSound sound = lingering.remove(id);
    if (sound != null) {
      sound.stop();
    }
  }

  private void startLinger(PlayerRef p, int durationTicks) {
    LingeringSound sound = linger(p);
    LingeringSound previous = lingering.put(p.uuid(), sound);
    if (previous != null) {
      previous.stop();
    }
    AdaptApi.scheduler().runEntity(p, () -> {
      lingering.remove(p.uuid(), sound);
      sound.stop();
    }, Math.max(1, durationTicks));
  }

  private VelocityBurst.Profile burstProfile() {
    Config config = getConfig();
    return VelocityBurst.Profile.builder()
        .baseHorizontalSpeed(config.baseHorizontalSpeed)
        .maxHorizontalSpeed(config.maxHorizontalSpeed)
        .accelerationPerTick(config.accelPerTick)
        .brakePerTick(config.brakePerTick)
        .stopThreshold(config.stopThreshold)
        .hardStopOnInvalidState(config.hardStopOnInvalidState)
        .fallbackInputVelocityThreshold(config.fallbackInputVelocityThreshold)
        .build();
  }

  public double getScale(int level, double healthFraction) {
    return 1D + HunterStruck.lowHealthBonus(getLowHealthBoost(level), healthFraction);
  }

  public double getLowHealthBoost(int level) {
    return getConfig().lowHealthBoostBase + (level * getConfig().lowHealthBoostPerLevel);
  }

  int getStrengthTicks(int level, double scale) {
    return scaledTicks(getConfig().strengthTicksPerLevel, scale) * level;
  }

  private static int scaledTicks(int ticks, double scale) {
    return (int) Math.round(ticks * scale);
  }

  @ConfigDescription("Being struck grants strength, speed and regeneration together for one hunger cost, stronger at low health.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Strength duration per level at full health, in ticks.", impact = "Higher values keep the extra attack damage longer.")
    int strengthTicksPerLevel = 40;
    @ConfigDoc(value = "Speed burst duration per level at full health, in ticks.", impact = "Higher values keep the speed burst longer.")
    int speedTicksPerLevel = 60;
    @ConfigDoc(value = "Regeneration duration per level at full health, in ticks.", impact = "Higher values heal for longer.")
    int regenTicksPerLevel = 40;
    @ConfigDoc(value = "Boost to strength and every duration near death, before level scaling.", impact = "Higher values make the frenzy grow more as health drops.")
    double lowHealthBoostBase = 0.5;
    @ConfigDoc(value = "Near-death boost added per level.", impact = "Higher values reward higher levels more.")
    double lowHealthBoostPerLevel = 0.25;
    @ConfigDoc(value = "Hunger amplifier before subtracting the level.", impact = "Higher values make the hunger cost harsher.")
    int hungerAmplifierBase = 10;
    @ConfigDoc(value = "Hunger duration per level for each frenzy, in ticks.", impact = "Higher values make each frenzy cost more food.")
    int hungerDurationTicks = 50;
    @ConfigDoc(value = "Poison amplifier before subtracting the level, applied when struck with no food left.", impact = "Higher values punish frenzying while starving.")
    int poisonAmplifierBase = 6;
    @ConfigDoc(value = "Poison duration when struck with no food left, in ticks.", impact = "Higher values punish frenzying while starving.")
    int poisonDurationTicks = 50;
    @ConfigDoc(value = "Base horizontal speed of the burst before amplifier scaling.", impact = "Higher values move faster during the burst.")
    double baseHorizontalSpeed = 0.13;
    @ConfigDoc(value = "Highest horizontal speed the burst can force.", impact = "Caps runaway momentum.")
    double maxHorizontalSpeed = 0.32;
    @ConfigDoc(value = "How fast the burst accelerates toward its target speed per tick.", impact = "Higher values accelerate faster.")
    double accelPerTick = 0.045;
    @ConfigDoc(value = "How fast burst velocity decays once movement input stops.", impact = "Higher values stop sooner.")
    double brakePerTick = 0.08;
    @ConfigDoc(value = "Horizontal velocity treated as fully stopped.", impact = "Higher values stop sooner.")
    double stopThreshold = 0.01;
    @ConfigDoc(value = "Clear burst velocity when the player enters an invalid state.", impact = "Prevents retained speed when state changes skip the normal flow.")
    boolean hardStopOnInvalidState = true;
    @ConfigDoc(value = "Movement threshold used when direct input is unavailable.", impact = "Only used on runtimes without player input access.")
    double fallbackInputVelocityThreshold = 0.0008;
  }
}
