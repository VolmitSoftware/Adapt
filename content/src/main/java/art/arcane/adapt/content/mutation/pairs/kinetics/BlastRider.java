package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.RayHit;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Nether, third ability: explosions throw the player high instead of hurting them, and the next smash
 * carries the blast's power. Mace and spear swings send ghast and blaze fireballs back at their shooter.
 */
public final class BlastRider extends PairAbility<BlastRider.Config> {
  static final Id CUE = Id.adapt("kinetics/blast_rider");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Id PLAYER_EXPLOSION = Id.minecraft("player_explosion");
  private static final Id BAD_RESPAWN = Id.minecraft("bad_respawn_point");
  private static final Id CRYSTAL = Id.minecraft("end_crystal");
  private static final Id CREEPER = Id.minecraft("creeper");
  private static final Id TNT = Id.minecraft("tnt");
  private static final Set<Id> FIREBALLS = Set.of(Id.minecraft("fireball"), Id.minecraft("small_fireball"));
  private static final Set<String> BLASTS = Set.of("explosion", "player_explosion", "fireball", "unattributed_fireball",
      "bad_respawn_point");
  private final Map<UUID, Long> launched = playerState();
  private final Map<UUID, Charge> charges = playerState();
  private final Set<UUID> returned = ConcurrentHashMap.newKeySet();

  public BlastRider(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().launchByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().smashPerPower, 0), 2);
    statLore(v, Format.pc(getConfig().playerBlastShare, 0), 3);
  }

  /** No damage from mob, natural and own blasts, a share from blasts a player caused; then the launch. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || !blast(e) || getActiveLevel(p) <= 0) {
      return;
    }
    EntityRef damager = e instanceof EntityDamageByEntityEvent by ? by.damager() : null;
    EntityRef cause = e instanceof EntityDamageByEntityEvent by ? by.causingEntity() : null;
    boolean crystal = damager != null && CRYSTAL.equals(damager.type());
    boolean bed = BAD_RESPAWN.equals(e.damageType());
    boolean played = cause instanceof PlayerRef || crystal || bed || PLAYER_EXPLOSION.equals(e.damageType());
    boolean ownReturn = damager != null && FIREBALLS.contains(damager.type()) && cause instanceof PlayerRef c
        && c.uuid().equals(p.uuid());
    boolean hurts = played && !ownReturn;
    e.setDamage(hurts ? e.damage() * getConfig().playerBlastShare : 0D);
    fire(p, null, p.location(), false, new Blast(power(damager, bed)));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && charged(p) && getActiveLevel(p) > 0) {
      fire(p, e.target(), e.target().location(), false, new Smash(e.target()));
    }
  }

  /** A fireball a mace or spear hits goes back; on Bukkit the mace_smash hit stands in for the smash attempt. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef p) || getActiveLevel(p) <= 0) {
      return;
    }
    if (returnable(p, e.entity()) && e.entity() instanceof ProjectileRef shot) {
      e.setCancelled(true);
      fire(p, null, shot.location(), false, new Return(shot));
    } else if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT && MACE_SMASH.equals(e.damageType())
        && e.entity() instanceof LivingRef target && charged(p)) {
      fire(p, target, target.location(), false, new Smash(target));
    }
  }

  /** A swing that connects with a fireball sends it back, as blaze fireballs cannot be hit any other way. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerAnimationEvent e) {
    PlayerRef p = e.player();
    if (e.animation() != PlayerAnimationEvent.Animation.ARM_SWING || getActiveLevel(p) <= 0
        || !KineticsKit.holdsMaceOrSpear(p)) {
      return;
    }
    RayHit hit = p.world().rayTraceEntityHit(p.eyeLocation().position(), p.location().direction(),
        getConfig().swingReach, getConfig().swingRaySize, (EntityRef candidate) -> returnable(p, candidate));
    if (hit != null && hit.entity() instanceof ProjectileRef shot) {
      fire(p, null, shot.location(), false, new Return(shot));
    }
  }

  /** The blast of a returned fireball breaks only what its thrower may break. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExplodeEvent e) {
    if (!returned.remove(e.entity().uuid())) {
      return;
    }
    if (e.entity() instanceof ProjectileRef shot && shot.shooter() instanceof PlayerRef owner) {
      e.blocks().removeIf((BlockRef block) -> !canBlockBreak(owner, block.location()));
    } else {
      e.blocks().clear();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Blast blast = context(Blast.class);
    if (blast != null) {
      AdaptApi.scheduler().runEntity(use.player(), () -> launch(use.player(), use.level(), blast.power()), 1L);
      return Outcome.QUIET;
    }
    Smash smash = context(Smash.class);
    if (smash != null) {
      return strike(use.player(), smash.target());
    }
    Return back = context(Return.class);
    return back == null ? Outcome.MISSED : send(use.player(), back.shot());
  }

  /** The next tick, after the vanilla push: more height, never more sideways than vanilla gave. */
  private void launch(PlayerRef p, int level, double power) {
    long now = AdaptApi.clock().tick();
    Long last = launched.get(p.uuid());
    if (!p.isOnline() || (last != null && now - last < getConfig().launchCooldownTicks)) {
      return;
    }
    Vec3 push = p.velocity();
    double lift = Math.max(push.y() * byLevel(getConfig().launchByLevel, level),
        ThreshingWind.launchSpeed(byLevel(getConfig().minHeightByLevel, level)));
    lift = Math.min(lift, ThreshingWind.launchSpeed(byLevel(getConfig().maxHeightByLevel, level)));
    double side = Math.min(1D, getConfig().sideShare);
    p.setVelocity(new Vec3(push.x() * side, lift, push.z() * side));
    launched.put(p.uuid(), now);
    charges.put(p.uuid(), new Charge(power * getConfig().smashPerPower, now + getConfig().chargeTicks));
    cue(p.location(), new FxCue(CUE, KineticsKit.args(this).integer("phase", 0).number("power", power).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.LARGE_SMOKE, 6, 0D, 0.2D, 0D, 0.4D, 0.02D)
            .particle(Particles.FLAME, 6, 0D, 0.2D, 0D, 0.3D, 0.03D));
  }

  private boolean charged(PlayerRef p) {
    Charge charge = charges.get(p.uuid());
    return charge != null && charge.until() > AdaptApi.clock().tick();
  }

  /** The boosted smash: the blast's power in extra damage and the target alight. */
  private Outcome strike(PlayerRef p, LivingRef target) {
    Charge charge = charges.get(p.uuid());
    if (charge == null || charge.until() <= AdaptApi.clock().tick() || !TargetRules.harmable(this, p, target)) {
      return Outcome.MISSED;
    }
    charges.remove(p.uuid());
    AbilityDamage.deal(target, charge.damage(), p);
    target.setFireTicks(Math.max(target.fireTicks(), getConfig().igniteTicks));
    NetherBurn.markIgnited(target, p);
    cue(target.location(), new FxCue(CUE, KineticsKit.args(this).integer("phase", 1).number("height", target.height())
        .build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.FLAME, 10, 0D, 0.1D, 0D, 0.8D, 0.04D)
        .sound(Id.minecraft("entity.generic.explode"), 0.6F, 1.2F));
    return Outcome.QUIET;
  }

  /** Sends the fireball back: at its shooter when the shooter is within the homing cone of the look, else along it. */
  private Outcome send(PlayerRef p, ProjectileRef shot) {
    EntityRef shooter = shot.shooter();
    Vec3 look = p.location().direction().normalize();
    Vec3 heading = look;
    if (shooter != null && !shooter.isDead()) {
      Vec3 to = shooter.location().add(0D, shooter.height() * 0.5D, 0D).position()
          .subtract(shot.location().position());
      if (to.lengthSquared() > 1.0E-6D) {
        double angle = Math.toDegrees(Math.acos(Math.max(-1D, Math.min(1D, look.dot(to.normalize())))));
        if (angle <= getConfig().homingDegrees) {
          heading = to.normalize();
        }
      }
    }
    shot.setShooter(p);
    shot.deflect(heading, p);
    if (returned.size() >= getConfig().maxTracked) {
      returned.clear();
    }
    returned.add(shot.uuid());
    Vec3 aim = heading;
    cue(shot.location(), new FxCue(CUE, KineticsKit.args(this).integer("phase", 2).number("dx", aim.x())
        .number("dy", aim.y()).number("dz", aim.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.particle(Particles.FLAME, 4, 0D, 0D, 0D, 0.2D, 0.02D)
            .sound(Id.minecraft("entity.ghast.shoot"), 0.6F, 1.1F));
    return Outcome.QUIET;
  }

  private boolean returnable(PlayerRef p, EntityRef candidate) {
    return candidate instanceof ProjectileRef shot && FIREBALLS.contains(candidate.type())
        && !p.uuid().equals(shot.shooterId()) && KineticsKit.holdsMaceOrSpear(p);
  }

  private double power(EntityRef damager, boolean bed) {
    if (bed) {
      return getConfig().bedPower;
    }
    if (damager == null) {
      return getConfig().defaultPower;
    }
    Id type = damager.type();
    if (CREEPER.equals(type)) {
      return getConfig().creeperPower;
    }
    if (TNT.equals(type)) {
      return getConfig().tntPower;
    }
    if (CRYSTAL.equals(type)) {
      return getConfig().crystalPower;
    }
    return FIREBALLS.contains(type) ? getConfig().fireballPower : getConfig().defaultPower;
  }

  private static boolean blast(EntityDamageEvent e) {
    return e.cause() == DamageCause.BLOCK_EXPLOSION || e.cause() == DamageCause.ENTITY_EXPLOSION
        || (e.damageType() != null && e.damageType().isMinecraft() && BLASTS.contains(e.damageType().path()));
  }

  private record Blast(double power) {
  }

  private record Smash(LivingRef target) {
  }

  private record Return(ProjectileRef shot) {
  }

  /** The extra smash damage a ride earned and the tick it runs out. */
  private record Charge(double damage, long until) {
  }

  @ConfigDescription("Explosions throw you high instead of hurting you and your next smash carries the blast's power. Mace and spear swings send ghast and blaze fireballs back at their shooter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Launch strength at levels 1, 2 and 3, as a multiple of vanilla explosion knockback.", impact = "Higher values throw you harder.")
    double[] launchByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Least height of a ride at levels 1, 2 and 3, in blocks.", impact = "Higher values lift you higher from small blasts.")
    double[] minHeightByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Most height of a ride at levels 1, 2 and 3, in blocks.", impact = "Higher values let big blasts throw you higher.")
    double[] maxHeightByLevel = {10D, 14D, 18D};
    @ConfigDoc(value = "Ticks between launches.", impact = "Higher values stop chained blasts from becoming flight.")
    int launchCooldownTicks = 40;
    @ConfigDoc(value = "Share of vanilla sideways push you keep; never above 1.", impact = "Lower values throw you straighter up.")
    double sideShare = 1D;
    @ConfigDoc(value = "Smash damage added for each point of blast power.", impact = "Higher values make the boosted smash hit harder.")
    double smashPerPower = 4D;
    @ConfigDoc(value = "How long the boosted smash stays ready after a ride, in ticks.", impact = "Higher values give more time to land.")
    int chargeTicks = 100;
    @ConfigDoc(value = "How long the boosted smash sets its target alight, in ticks.", impact = "Higher values burn the target longer.")
    int igniteTicks = 80;
    @ConfigDoc(value = "Share of damage you still take from blasts a player caused.", impact = "Higher values make player blasts more dangerous.")
    double playerBlastShare = 0.5D;
    @ConfigDoc(value = "Blast power of a creeper.", impact = "Scales the boosted smash after a creeper ride.")
    double creeperPower = 3D;
    @ConfigDoc(value = "Blast power of primed TNT.", impact = "Scales the boosted smash after a TNT ride.")
    double tntPower = 4D;
    @ConfigDoc(value = "Blast power of an end crystal.", impact = "Scales the boosted smash after a crystal ride.")
    double crystalPower = 6D;
    @ConfigDoc(value = "Blast power of a bed or respawn anchor.", impact = "Scales the boosted smash after a bed or anchor ride.")
    double bedPower = 5D;
    @ConfigDoc(value = "Blast power of a ghast or blaze fireball.", impact = "Scales the boosted smash after a fireball ride.")
    double fireballPower = 1D;
    @ConfigDoc(value = "Blast power of any other explosion.", impact = "Scales the boosted smash after other rides.")
    double defaultPower = 3D;
    @ConfigDoc(value = "Reach of a swing that sends a fireball back, in blocks.", impact = "Higher values catch fireballs from farther.")
    double swingReach = 4D;
    @ConfigDoc(value = "Width of the swing's ray, in blocks.", impact = "Higher values forgive a worse aim.")
    double swingRaySize = 0.6D;
    @ConfigDoc(value = "How far off the shooter your look may be for a returned fireball to home on it, in degrees.", impact = "Higher values home from wider angles.")
    double homingDegrees = 30D;
    @ConfigDoc(value = "Most returned fireballs tracked for their block rules at once.", impact = "Higher values track more fireballs before the list resets.")
    int maxTracked = 256;
  }
}
