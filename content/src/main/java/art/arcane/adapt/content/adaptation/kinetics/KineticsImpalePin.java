package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.ToIntBiFunction;

public class KineticsImpalePin extends SimpleAdaptation<KineticsImpalePin.Config> {
  public static final Id ID = Id.adapt("kinetics/impale_pin");
  private static final Id PISTON_EXTEND = Id.minecraft("block.piston.extend");
  private static final Rgb PIN = Rgb.of(0xB7D4E8);

  private final Cooldowns targetCooldowns = cooldowns();
  private final KineticsPin pin = new KineticsPin(this);
  /** Pikeman: how often a pinned enemy is checked for standing inside the dead zone, in ticks. */
  private static final long GUARD_CHECK_TICKS = 5L;
  private final Map<UUID, TaskHandle> guards = new ConcurrentHashMap<>();
  private static final Map<Id, ToIntBiFunction<PlayerRef, LivingRef>> TIERS = new ConcurrentHashMap<>();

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
    PlayerRef holder = e.damager() instanceof PlayerRef damager ? damager : null;
    MeleeContext combat = resolveMeleeContext(e, (ItemRef item) -> holder == null ? ItemKinds.isSpear(item)
        : KineticsSpears.holds(holder, item));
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
    int tier = getSlowTier(combat.level()) + contributedTier(p, target);
    pin.pin(p, target, duration, tier);
    Pikeman.pinned(this, p, target, duration);
    if (masterworked(p)) {
      LivingRef neighbour = nearestNeighbour(p, target);
      if (neighbour != null) {
        pin.pin(p, neighbour, duration, tier);
        Pikeman.pinned(this, p, neighbour, duration);
      }
    }
  }

  @Override
  public void unregister() {
    for (TaskHandle guard : guards.values()) {
      guard.cancel();
    }
    guards.clear();
    super.unregister();
  }

  /**
   * Pikeman: until the pin of {@code durationTicks} ends, {@code target} is shoved out whenever it stands inside the dead
   * zone of {@code p}'s spear, at most once per interval.
   */
  void guard(PlayerRef p, LivingRef target, int durationTicks) {
    long ends = AdaptApi.clock().tick() + durationTicks;
    long interval = Math.max(1L, getPikemanShoveMillis() / 50L);
    AtomicLong nextShove = new AtomicLong(0L);
    UUID id = target.uuid();
    TaskHandle task = AdaptApi.scheduler().repeatEntity(target, () -> {
      long now = AdaptApi.clock().tick();
      if (!isRuntimeRegistered() || !target.isValid() || target.isDead() || !p.isOnline() || now > ends) {
        unguard(id);
        return;
      }
      if (now >= nextShove.get() && shoveOut(p, target)) {
        nextShove.set(now + interval);
      }
    }, GUARD_CHECK_TICKS, GUARD_CHECK_TICKS, () -> unguard(id));
    TaskHandle previous = guards.put(id, task);
    if (previous != null) {
      previous.cancel();
    }
  }

  private void unguard(UUID target) {
    TaskHandle task = guards.remove(target);
    if (task != null) {
      task.cancel();
    }
  }

  /** Shoves {@code target} away from {@code p} when it stands inside the dead zone of the spear in hand. */
  private boolean shoveOut(PlayerRef p, LivingRef target) {
    if (!KineticsSpears.holds(p, p.inventory().mainHand())
        || !(AdaptApi.content().adaptation(KineticsDeadZone.ID).orElse(null) instanceof KineticsDeadZone zone)) {
      return false;
    }
    int level = zone.getActiveLevel(p);
    Loc center = p.location();
    Loc at = target.location();
    if (level <= 0 || !center.sameWorld(at) || !KineticsDeadZone.inDeadZone(center.distance(at), zone.getDeadZoneRange(level))) {
      return false;
    }
    boolean allowed = target instanceof PlayerRef ? canPVP(p, at) : canPVE(p, at);
    if (!allowed) {
      return false;
    }
    Vec3 shove = KineticsDeadZone.shoveVector(center.position(), at.position(), zone.getShoveForce(level));
    target.setVelocity(target.velocity().multiply(KineticsDeadZone.SHOVE_DAMPING).add(shove));
    shoveFx(p, target, shove);
    return true;
  }

  /** Pikeman's push: a thrust down the shaft into the mob at the spear side, and its heels skidding back. */
  private void shoveFx(PlayerRef p, LivingRef target, Vec3 shove) {
    Loc at = target.location();
    double drop = target.height() * 0.5D;
    Loc contact = contact(at, p.location(), drop);
    double shaft = contact.position().subtract(p.location().position().add(0D, 1D, 0D)).length();
    BlockRef feet = at.world().blockAt(at);
    BlockRef ground = feet.isSolid() ? feet : feet.relative(BlockFace.DOWN);
    Fx.cue(this, contact, new FxCue(KineticsMotionIds.CUE_PIKEMAN_SHOVE, FxArgs.builder().vector("direction", shove).number("shaft", shaft)
            .number("drop", drop).id("block", ground.type()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> {
          Vec3 along = shove.withY(0D);
          Vec3 drift = along.lengthSquared() > 1.0E-6D ? along.normalize().multiply(0.2D) : Vec3.ZERO;
          fx.particle(Particles.blockCrack(ground.state()), 3, drift.x(), -drop, drift.z(), 0.1D, 0D);
          fx.particle(Particles.CLOUD, 2, drift.x(), -drop + 0.05D, drift.z(), 0.05D, 0.03D);
          fx.particle(Particles.CRIT, 1, 0D, 0D, 0D, 0D, 0D);
          fx.sound(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.4F, 0.9F);
          fx.sound(PISTON_EXTEND, 0.25F, 1.2F);
        });
  }

  /** Where the spear bites: the mob's mid-height moved 0.3 toward the player. */
  static Loc contact(Loc mob, Loc player, double drop) {
    Vec3 toward = player.position().subtract(mob.position()).withY(0D);
    Vec3 step = toward.lengthSquared() > 1.0E-6D ? toward.normalize().multiply(0.3D) : Vec3.ZERO;
    return mob.add(step.x(), drop, step.z());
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

  /**
   * Impale Pin's slowness on {@code target} at the attacker's level plus {@code tierBonus}, with its own duration and
   * per-target recharge; no damage. Nothing happens without Impale Pin.
   */
  public void pin(PlayerRef attacker, LivingRef target, int tierBonus) {
    int level = getActiveLevel(attacker);
    if (level <= 0 || target == null || !target.isValid() || target.isDead() || !canDamageTarget(attacker, target)
        || !targetCooldowns.isReady(target.uuid(), getConfig().targetCooldownMs)) {
      return;
    }
    targetCooldowns.mark(target.uuid());
    pin.pin(attacker, target, getDurationTicks(level), getSlowTier(level) + Math.max(0, tierBonus));
  }

  /** Adds slowness tiers to the pins Impale Pin lands on its own hits; the highest contribution wins. */
  public static void contributeTier(Id source, ToIntBiFunction<PlayerRef, LivingRef> bonus) {
    TIERS.put(source, bonus);
  }

  private static int contributedTier(PlayerRef p, LivingRef target) {
    int best = 0;
    for (ToIntBiFunction<PlayerRef, LivingRef> bonus : TIERS.values()) {
      best = Math.max(best, bonus.applyAsInt(p, target));
    }
    return best;
  }

  /** Pikeman: the default gap between shoves, which the Mastery text names on servers without spears. */
  public static final long PIKEMAN_SHOVE_MILLIS = 2500L;

  /** Pikeman: milliseconds between shoves of one pinned enemy inside the dead zone. */
  public long getPikemanShoveMillis() {
    return Math.max(50L, getConfig().pikemanShoveMillis);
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
    @ConfigDoc(value = "Pikeman Mastery: milliseconds between shoves of a pinned enemy inside your spear's dead zone.", impact = "Lower values shove pinned enemies out more often.")
    long pikemanShoveMillis = PIKEMAN_SHOVE_MILLIS;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 5;
      initialCost = 1;
    }
  }
}
