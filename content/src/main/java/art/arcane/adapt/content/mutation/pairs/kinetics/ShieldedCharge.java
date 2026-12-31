package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Kinetics leading Blocking, second ability: sprinting with a spear and a lowered shield in the off hand is a cavalry
 * charge on foot. Charge Lance keeps its whole speed, the first shot from the front goes back at its shooter on one
 * shared cooldown, and the first creature run into is thrown down.
 */
public final class ShieldedCharge extends PairAbility<ShieldedCharge.Config> {
  static final Id CUE = Id.adapt("kinetics/shielded_charge");
  private static final Id SHIELD_BLOCK = Id.minecraft("item.shield.block");
  private static final Id ANVIL_LAND = Id.minecraft("block.anvil.land");
  private static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));
  private static final Id TRIDENT = Id.minecraft("trident");
  private static final Set<Id> FIREBALLS = Set.of(Id.minecraft("fireball"), Id.minecraft("small_fireball"));
  private final Map<UUID, Long> reflectReady = playerState();
  private final Map<UUID, Boolean> knocked = playerState();

  public ShieldedCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_door"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(kinds(level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().reflectCooldownMillisByLevel, level), 1), 2);
    statLore(v, Format.f(byLevel(getConfig().knockBlocksByLevel, level), 0), 3);
  }

  /** The first creature run into during a charge is knocked down; the charge ends with the sprint. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (!e.changedPosition() || getActiveLevel(p) <= 0) {
      return;
    }
    if (!charging(p)) {
      knocked.remove(p.uuid());
      return;
    }
    if (knocked.containsKey(p.uuid())) {
      return;
    }
    LivingRef struck = collision(p, e.to());
    if (struck != null) {
      fire(p, struck, struck.location(), false, new Knock(struck));
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || !(e.damager() instanceof ProjectileRef shot)) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0 || !charging(p) || !reflects(shot.type(), level) || !frontal(p, shot)
        || AdaptApi.clock().millis() < reflectReady.getOrDefault(p.uuid(), 0L)) {
      return;
    }
    fire(p, shot.shooter(), shot.location(), false, new Reflect(e, shot));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Reflect reflect = context(Reflect.class);
    if (reflect != null) {
      return reflect(p, reflect, use.level());
    }
    Knock knock = context(Knock.class);
    return knock == null ? Outcome.MISSED : knockDown(p, knock.target(), use.level());
  }

  /** Sprinting with a spear in the main hand and a shield in the off hand, on foot. */
  boolean charging(PlayerRef p) {
    return p.isSprinting() && p.vehicle() == null && ItemKinds.isSpear(p.inventory().mainHand())
        && BlockingShields.isShield(p.inventory().offHand());
  }

  private Outcome reflect(PlayerRef p, Reflect reflect, int level) {
    double damage = reflect.hit().damage();
    if (!BlockingMirrorBlock.reflect(this, p, reflect.shot(), level)) {
      return Outcome.MISSED;
    }
    reflect.hit().setCancelled(true);
    BlockingShields.wear(this, p, Math.max(0, (int) Math.ceil(damage) - 1));
    long millis = byLevel(getConfig().reflectCooldownMillisByLevel, level);
    reflectReady.put(p.uuid(), AdaptApi.clock().millis() + millis);
    HudStatus.cooldown(p, this, millis);
    Vec3 back = p.location().direction().withY(0D);
    cue(p, new FxCue(CUE, KineticsKit.args(this).integer("phase", 0).vector("direction", back).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .burst(Particles.CRIT, 6, 0.25D)
            .dustBurst(SkillMaterial.BLOCKING_GLASS, 4, 0.2D, 0.6F)
            .sound(SHIELD_BLOCK, 0.8F, 1.3F));
    return Outcome.QUIET;
  }

  private Outcome knockDown(PlayerRef p, LivingRef target, int level) {
    if (!target.isValid() || target.isDead()) {
      return Outcome.MISSED;
    }
    knocked.put(p.uuid(), Boolean.TRUE);
    BlockingBulwarkBash.shove(this, p, target, byLevel(getConfig().knockBlocksByLevel, level), 0);
    if (!(target instanceof PlayerRef)) {
      Roots.daze(this, target, getConfig().stunTicks, p);
    }
    Loc feet = target.location();
    Vec3 push = feet.position().subtract(p.location().position()).withY(0D);
    cue(feet, new FxCue(CUE, KineticsKit.args(this).integer("phase", 1).vector("direction", push)
            .id("block", KineticsKit.ground(target).type()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(KineticsKit.ground(target).state()), 8, 0D, 0.1D, 0D, 0.4D, 0.1D)
            .dustRing(SkillMaterial.KINETICS_AIR, 0.8D, 10, 0.8F)
            .sound(ANVIL_LAND, 0.4F, 0.8F));
    return Outcome.QUIET;
  }

  /** The nearest creature in front that the charge has run into, or null. */
  private LivingRef collision(PlayerRef p, Loc at) {
    Vec3 facing = at.direction().withY(0D);
    if (facing.lengthSquared() < 1.0E-6D) {
      return null;
    }
    Vec3 ahead = facing.normalize();
    List<LivingRef> near = KineticsKit.foes(this, p, at, getConfig().contactRadius, getConfig().contactCandidates);
    for (LivingRef foe : near) {
      Vec3 toward = foe.location().position().subtract(at.position()).withY(0D);
      boolean movable = foe instanceof PlayerRef || TargetRules.movable(p, foe);
      if (movable && toward.lengthSquared() > 1.0E-6D && toward.normalize().dot(ahead) > 0D) {
        return foe;
      }
    }
    return null;
  }

  /** The shot comes at the player's face: it travels against their level facing. */
  private static boolean frontal(PlayerRef p, ProjectileRef shot) {
    Vec3 facing = p.location().direction().withY(0D);
    Vec3 incoming = shot.velocity().withY(0D);
    if (facing.lengthSquared() < 1.0E-6D) {
      return false;
    }
    if (incoming.lengthSquared() < 1.0E-6D) {
      return BlockingShields.inFront(p, shot);
    }
    return facing.normalize().dot(incoming.normalize()) < 0D;
  }

  /** Projectile kinds sent back at {@code level}: arrows, then tridents, then fireballs. */
  private int kinds(int level) {
    return Math.max(1, Math.min(3, level));
  }

  private boolean reflects(Id type, int level) {
    return ARROWS.contains(type) || (kinds(level) >= 2 && TRIDENT.equals(type)) || (kinds(level) >= 3 && FIREBALLS.contains(type));
  }

  private record Reflect(EntityDamageByEntityEvent hit, ProjectileRef shot) {
  }

  private record Knock(LivingRef target) {
  }

  @ConfigDescription("Sprinting with a spear and a shield in your off hand keeps your full charge speed. A shot from the front is sent back, and the first creature you run into is knocked down.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time before the guard sends another shot back at levels 1, 2 and 3, in milliseconds; one timer for every kind of shot.", impact = "Lower values send back more of a volley.")
    long[] reflectCooldownMillisByLevel = {3000L, 2500L, 2000L};
    @ConfigDoc(value = "How far the first creature run into is thrown at levels 1, 2 and 3, in blocks.", impact = "Higher values clear the path farther.")
    double[] knockBlocksByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How long a knocked down mob cannot act, in ticks.", impact = "Higher values hold mobs down longer.")
    int stunTicks = 10;
    @ConfigDoc(value = "How close a creature must be to count as run into, in blocks.", impact = "Higher values knock creatures down from farther away.")
    double contactRadius = 1.2D;
    @ConfigDoc(value = "Most creatures looked at for a collision on each move.", impact = "Higher values look through bigger crowds.")
    int contactCandidates = 4;
  }
}
