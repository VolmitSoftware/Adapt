package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToDoubleFunction;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;


public class KineticsChargeLance extends SimpleAdaptation<KineticsChargeLance.Config> {
  public static final Id ID = Id.adapt("kinetics/charge_lance");
  private final Cooldowns cooldowns = cooldowns();
  private final KineticsStride stride = new KineticsStride(playerState());
  private final KineticsPin pin = new KineticsPin(this);
  private final Map<UUID, Dash> dashes = playerState();
  private static final Map<UUID, SpeedGrant> OVERRIDES = new ConcurrentHashMap<>();
  private static final Map<Id, ToDoubleFunction<PlayerRef>> CONTRIBUTIONS = new ConcurrentHashMap<>();

  public KineticsChargeLance() {
    super(ID);
    needs(PlatformNeed.item("iron_spear"));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_spear"));
    setInterval(9999);
    pulseOwners(() -> 500L, KineticsLanceSpeed::hasGrants, (UUID id) -> MotionGrant.live(),
        (PlayerRef p) -> KineticsLanceSpeed.grant(p, ID, getActiveLevel(p)));
  }

  @Override
  public void unregister() {
    stride.clear();
    OVERRIDES.clear();
    KineticsLanceSpeed.withdraw(ID);
    super.unregister();
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getSpeedDamageFactor(level), 2), 1);
    statLore(v, Format.pc(getBonusCap(level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent event) {
    PlayerRef player = event.player();
    stride.track(event, player.vehicle() == null && hasActiveAdaptation(player)
        && KineticsSpears.holds(player, player.inventory().mainHand()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent event) {
    stride.forget(event.player().uuid());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef holder = e.damager() instanceof PlayerRef damager ? damager : null;
    MeleeContext combat = resolveMeleeContext(e, (ItemRef item) -> holder == null ? ItemKinds.isSpear(item)
        : KineticsSpears.holds(holder, item));
    if (combat == null) {
      return;
    }

    PlayerRef p = combat.attacker();
    if (p.vehicle() != null) {
      return;
    }

    if (!cooldowns.isReady(p.uuid(), getConfig().cooldownMs)) {
      return;
    }

    double speed = Math.max(Math.max(KineticsLanceSpeed.speed(p, stride.speed(p)), Charger.dashSpeed(this, p)),
        contributed(p));
    speed = Math.max(speed, takeOverride(p, combat.target().uuid()));
    double bonus = chargeBonus(speed, getConfig().minSpeed, getSpeedDamageFactor(combat.level()), getBonusCap(combat.level()));
    if (bonus <= 0D) {
      return;
    }

    cooldowns.mark(p.uuid(), getConfig().cooldownMs);
    e.setDamage(e.damage() * (1D + bonus));
    addStat(p, "kinetics.lance.charges", 1);
    if (bonus >= getBonusCap(combat.level()) && masterworked(p)) {
      pin.pin(p, combat.target(), getConfig().masterworkPinTicks, getConfig().masterworkPinTier);
    }
    cue(p, new FxCue(KineticsMotionIds.CUE_CHARGE, FxArgs.builder().number("bonus", bonus).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
        });
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    dashes.remove(player.uuid());
  }

  /** Charger: {@code speed} in blocks per tick, the horizontal speed of the lunge {@code p} just dashed. */
  void dashed(PlayerRef p, double speed) {
    dashes.put(p.uuid(), new Dash(speed, System.currentTimeMillis()));
  }

  /** Charger: the speed of {@code p}'s latest lunge while it is fresh enough to score, else 0. */
  double dash(PlayerRef p) {
    Dash dash = dashes.get(p.uuid());
    return dash != null && System.currentTimeMillis() - dash.at() <= getConfig().chargerDashMillis ? dash.speed() : 0D;
  }

  private record Dash(double speed, long at) {
  }

  private record SpeedGrant(@Nullable UUID target, double speed, long untilMillis) {
  }

  /**
   * The player's next spear hit before {@code untilMillis}, on {@code target} when set, counts {@code speed} as its
   * Charge Lance speed; one use per grant.
   */
  public static void overrideSpeed(PlayerRef player, @Nullable UUID target, double speed, long untilMillis) {
    OVERRIDES.put(player.uuid(), new SpeedGrant(target, speed, untilMillis));
  }

  private static double takeOverride(PlayerRef player, UUID target) {
    SpeedGrant override = OVERRIDES.get(player.uuid());
    if (override == null) {
      return 0D;
    }
    if (System.currentTimeMillis() > override.untilMillis()) {
      OVERRIDES.remove(player.uuid(), override);
      return 0D;
    }
    if (override.target() != null && !override.target().equals(target)) {
      return 0D;
    }
    OVERRIDES.remove(player.uuid(), override);
    return override.speed();
  }

  /** An extra speed sample in blocks per tick, taken with max beside Lance Speed and Charger's dash. */
  public static Subscription contributeSpeed(Id source, ToDoubleFunction<PlayerRef> speed) {
    CONTRIBUTIONS.put(source, speed);
    return () -> CONTRIBUTIONS.remove(source, speed);
  }

  private static double contributed(PlayerRef player) {
    double best = 0D;
    for (ToDoubleFunction<PlayerRef> contribution : CONTRIBUTIONS.values()) {
      double value = contribution.applyAsDouble(player);
      if (Double.isFinite(value) && value > best) {
        best = value;
      }
    }
    return best;
  }

  private double getSpeedDamageFactor(int level) {
    return getConfig().speedDamageFactorBase + (getLevelPercent(level) * getConfig().speedDamageFactorFactor);
  }

  private double getBonusCap(int level) {
    return getConfig().bonusCapBase + (getLevelPercent(level) * getConfig().bonusCapFactor);
  }

  public static double horizontalSpeed(double velocityX, double velocityZ) {
    return Math.sqrt((velocityX * velocityX) + (velocityZ * velocityZ));
  }

  public static double chargeBonus(double horizontalSpeed, double minSpeed, double factor, double cap) {
    if (!Double.isFinite(horizontalSpeed) || horizontalSpeed < minSpeed) {
      return 0D;
    }

    return Math.max(0D, Math.min(cap, horizontalSpeed * factor));
  }

  @ConfigDescription("Spear hits scale with your speed. Hit them at a run.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base multiplier converting horizontal speed into bonus damage fraction.", impact = "Higher values reward fast charges with more bonus damage from level one.")
    double speedDamageFactorBase = 0.8;
    @ConfigDoc(value = "Additional speed-to-damage multiplier gained as levels increase.", impact = "Higher values make max-level charges hit harder at speed.")
    double speedDamageFactorFactor = 1.2;
    @ConfigDoc(value = "Minimum horizontal speed required for a charge bonus to apply.", impact = "Lower values trigger the bonus while barely moving; higher values require a real sprint.")
    double minSpeed = 0.18;
    @ConfigDoc(value = "Base cap on the bonus damage fraction per hit.", impact = "Higher values allow larger charge bonuses from level one.")
    double bonusCapBase = 0.5;
    @ConfigDoc(value = "Additional bonus-damage cap gained as levels increase.", impact = "Higher values raise the max-level charge damage ceiling.")
    double bonusCapFactor = 0.75;
    @ConfigDoc(value = "Minimum delay between charge bonuses in milliseconds.", impact = "Higher values space out charge hits; lower values allow faster repeats.")
    long cooldownMs = 1500;
    @ConfigDoc(value = "Masterwork: ticks a charge hit at the bonus cap pins its target.", impact = "Higher values keep capped charge targets pinned longer.")
    int masterworkPinTicks = 40;
    @ConfigDoc(value = "Masterwork: slowness amplifier of the pin a capped charge hit applies.", impact = "Higher values slow capped charge targets more.")
    int masterworkPinTier = 1;
    @ConfigDoc(value = "Charger Mastery: milliseconds after a lunge in which spear hits are scored at the lunge's dash speed.", impact = "Higher values let a later hit still use the dash speed.")
    long chargerDashMillis = 1200;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }
}
