package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

public class KineticsImpalePin extends SimpleAdaptation<KineticsImpalePin.Config> {
  public static final Id ID = Id.adapt("kinetics/impale_pin");
  private static final Rgb PIN = Rgb.of(0xB7D4E8);

  private final Cooldowns targetCooldowns = cooldowns();
  private final KineticsPin pin = new KineticsPin(this);

  public KineticsImpalePin() {
    super(ID);
    needs(PlatformNeed.item("iron_spear"));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("cobweb"));
    setInterval(9999);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getSweetMax(level), 1), 1);
    statLore(v, Format.duration(getDurationTicks(level) * 50D, 1), 2);
  }

  @Override
  public void onTick() {
    targetCooldowns.clearExpired(getConfig().targetCooldownMs);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null) {
      return;
    }

    PlayerRef p = combat.attacker();
    LivingRef target = combat.target();
    Loc eye = p.eyeLocation();
    double distance = distanceToBounds(eye.x(), eye.y(), eye.z(), target.boundingBox());
    if (!inSweetRange(distance, getConfig().sweetMin, getSweetMax(combat.level()))) {
      return;
    }

    if (!targetCooldowns.isReady(target.uuid(), getConfig().targetCooldownMs)) {
      return;
    }

    targetCooldowns.mark(target.uuid());
    int duration = getDurationTicks(combat.level());
    int tier = getSlowTier(combat.level());
    pin.pin(p, target, duration, tier);
    if (masterworked(p)) {
      LivingRef neighbour = nearestNeighbour(p, target);
      if (neighbour != null) {
        pin.pin(p, neighbour, duration, tier);
      }
    }
  }

  /** Masterwork: the closest other mob beside a pinned target, which the pin catches too; null for none. */
  private LivingRef nearestNeighbour(PlayerRef p, LivingRef target) {
    Loc at = target.location();
    double radius = getConfig().masterworkNeighbourRadius;
    LivingRef nearest = null;
    double nearestSquared = radius * radius;
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef)) {
      LivingRef mob = (LivingRef) entity;
      if (mob.uuid().equals(target.uuid()) || mob.uuid().equals(p.uuid()) || mob.isDead()
          || p.uuid().equals(mob.tameOwner()) || isProtectedFriendly(p, mob)) {
        continue;
      }
      Loc mobAt = mob.location();
      double squared = mobAt.distanceSquared(at);
      if (squared > nearestSquared) {
        continue;
      }
      boolean allowed = mob instanceof PlayerRef ? canPVP(p, mobAt) : canPVE(p, mobAt);
      if (allowed) {
        nearest = mob;
        nearestSquared = squared;
      }
    }
    return nearest;
  }

  public double getSweetMax(int level) {
    return getConfig().sweetMaxBase + (getLevelPercent(level) * getConfig().sweetMaxFactor);
  }

  private int getSlowTier(int level) {
    return slowTier(getConfig().slowTierBase, getConfig().slowTierFactor, getLevelPercent(level));
  }

  private int getDurationTicks(int level) {
    return durationTicks(getConfig().durationTicksBase, getConfig().durationTicksFactor, getLevelPercent(level));
  }

  static boolean inSweetRange(double distance, double min, double max) {
    return Double.isFinite(distance) && distance >= min && distance <= max;
  }

  static double distanceToBounds(double x, double y, double z, Box bounds) {
    if (bounds == null || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
      return Double.NaN;
    }

    double dx = axisDistance(x, bounds.minX(), bounds.maxX());
    double dy = axisDistance(y, bounds.minY(), bounds.maxY());
    double dz = axisDistance(z, bounds.minZ(), bounds.maxZ());
    return Math.sqrt((dx * dx) + (dy * dy) + (dz * dz));
  }

  private static double axisDistance(double value, double min, double max) {
    if (value < min) {
      return min - value;
    }
    if (value > max) {
      return value - max;
    }
    return 0D;
  }

  public static int slowTier(double base, double factor, double levelPercent) {
    return Math.max(0, (int) Math.round(base + (levelPercent * factor)));
  }

  public static int durationTicks(double base, double factor, double levelPercent) {
    return Math.max(10, (int) Math.round(base + (levelPercent * factor)));
  }

  static void pinFx(Adaptation<?> owner, PlayerRef p, Loc at) {
    Fx.cue(owner, at, FxCue.of(KineticsMotionIds.CUE_IMPACT), FxPriority.COMBAT, FxKind.FUNCTIONAL, p, (FxEmitter fx) -> {
      MotionRigs.impact(owner, at, 0.8D, PIN, 6, FxKind.FUNCTIONAL, p);
      fx.dustBurst(PIN, 4, 0.3D, 1F).sound(Sounds.BLOCK_CHAIN_PLACE, 0.45F, 0.65F);
    });
  }

  @ConfigDescription("Spear hits at sweet range pin the target with heavy slowness.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Minimum distance in blocks for a hit to count as sweet range.", impact = "Lower values let point-blank hits pin; higher values demand more spacing.")
    double sweetMin = 3.0;
    @ConfigDoc(value = "Base maximum distance in blocks for the sweet-range band.", impact = "Higher values widen the pinning band from level one.")
    double sweetMaxBase = 5.0;
    @ConfigDoc(value = "Additional maximum sweet-range distance gained as levels increase.", impact = "Higher values widen the pinning band further at max level.")
    double sweetMaxFactor = 1.5;
    @ConfigDoc(value = "Base slowness amplifier applied on a sweet-range pin.", impact = "Higher values slow pinned targets more from level one.")
    double slowTierBase = 0;
    @ConfigDoc(value = "Additional slowness amplifier gained as levels increase, rounded to an integer.", impact = "Higher values slow pinned targets more at max level.")
    double slowTierFactor = 2;
    @ConfigDoc(value = "Base slowness duration in ticks applied on a pin.", impact = "Higher values keep targets pinned longer from level one.")
    double durationTicksBase = 40;
    @ConfigDoc(value = "Additional slowness duration in ticks gained as levels increase.", impact = "Higher values keep targets pinned longer at max level.")
    double durationTicksFactor = 50;
    @ConfigDoc(value = "Minimum delay between pins on the same target in milliseconds.", impact = "Higher values prevent chain-pinning one target; lower values allow faster re-pins.")
    long targetCooldownMs = 2500;
    @ConfigDoc(value = "Masterwork: radius in blocks around a pinned target in which the pin catches one more mob.", impact = "Higher values let the pin reach a second mob standing farther away.")
    double masterworkNeighbourRadius = 1.5;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 5;
      initialCost = 1;
    }
  }
}
