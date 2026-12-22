package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Blocking leading Kinetics, third ability: a landed bash carries the bearer's speed. It adds damage and knockback for
 * every block per second the bearer moves, and the creature flies off as a missile for up to a second, hurting itself
 * on the first wall and every creature it runs into.
 */
public final class MomentumBash extends ShieldAbility<MomentumBash.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final double TICKS_PER_SECOND = 20D;
  private static final double FLOOR_CLEARANCE = 0.1D;
  private static final int PHASE_THROW = 0;
  private static final int PHASE_WALL = 1;
  private static final int PHASE_BOWL = 2;
  private final Map<UUID, Flight> flights = playerState();

  public MomentumBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("minecart"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void unregister() {
    for (Flight flight : flights.values()) {
      flight.cancel();
    }
    flights.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerSpeedByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().maxBonus, 0), 2);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    fire(striker, target, target.location(), false);
  }

  /** The bearer's speed in blocks per second at this tick; nothing while riding or in a Riptide spin. */
  static double speed(PlayerRef p) {
    if (p.vehicle() != null || p.pose() == Pose.SPIN_ATTACK) {
      return 0D;
    }
    return p.movement().length() * TICKS_PER_SECOND;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    Config c = getConfig();
    double speed = speed(p);
    if (target == null || speed < c.minSpeed || !TargetRules.harmable(this, p, target)) {
      return Outcome.MISSED;
    }
    boolean player = target instanceof PlayerRef;
    double bonus = Math.min(player ? c.playerMaxBonus : c.maxBonus, speed * byLevel(c.damagePerSpeedByLevel, use.level()));
    AbilityDamage.deal(target, bonus, p);
    Vec3 along = target.location().position().subtract(p.location().position()).withY(0D);
    Vec3 dir = along.lengthSquared() < 1.0E-6D ? GuardFx.level(p) : along.normalize();
    boolean thrown = player || TargetRules.movable(p, target);
    if (thrown) {
      Vec3 launch = dir.multiply(Math.min(c.maxThrowSpeed, speed * c.throwPerSpeed)).withY(c.throwLift);
      AdaptApi.scheduler().runEntity(target, () -> {
        if (target.isValid() && !target.isDead()) {
          target.setVelocity(launch);
          if (!player) {
            fly(p, target);
          }
        }
      });
    }
    GuardFx.cue(this, target, BlockingDeclarations.CUE_MOMENTUM_BASH, FxArgs.builder().integer("phase", PHASE_THROW)
            .integer("ticks", thrown && !player ? c.flightTicks : 0).vector("dir", dir).build(), FxPriority.COMBAT,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .trail(Particles.CLOUD, -dir.x(), 0D, -dir.z(), 1.2D, 6)
            .dustBurst(SkillMaterial.KINETICS_AIR, 4, 0.3D, 0.7F)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.9F, 0.9F));
    return Outcome.QUIET;
  }

  /** The missile: each tick the box it moves into is checked for a solid block, then for creatures in its way. */
  private void fly(PlayerRef p, LivingRef missile) {
    Flight old = flights.remove(p.uuid());
    if (old != null) {
      old.cancel();
    }
    Config c = getConfig();
    Set<UUID> struck = new HashSet<>();
    struck.add(missile.uuid());
    struck.add(p.uuid());
    int[] ticks = {0};
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    Flight flight = new Flight(task);
    flights.put(p.uuid(), flight);
    task.set(AdaptApi.scheduler().repeatEntity(missile, () -> {
      Vec3 v = missile.velocity();
      boolean over = !missile.isValid() || missile.isDead() || ticks[0]++ >= c.flightTicks
          || v.withY(0D).lengthSquared() < c.minFlightSpeed * c.minFlightSpeed || step(p, missile, v, struck);
      if (over) {
        flights.remove(p.uuid(), flight);
        flight.cancel();
      }
    }, 1L, 1L, () -> flights.remove(p.uuid(), flight)));
  }

  /** One tick of flight; true when the missile hit a wall and stops. */
  private boolean step(PlayerRef p, LivingRef missile, Vec3 v, Set<UUID> struck) {
    Config c = getConfig();
    double impact = Math.min(c.maxImpactDamage, v.length() * TICKS_PER_SECOND * c.impactPerSpeed);
    Box next = missile.boundingBox().shift(v.x(), 0D, v.z());
    if (solidIn(missile.world(), next)) {
      AbilityDamage.deal(missile, impact, p);
      missile.setVelocity(new Vec3(0D, Math.min(0D, v.y()), 0D));
      Vec3 dir = v.withY(0D).normalize();
      GuardFx.cue(this, missile.location().add(dir.multiply(missile.width() * 0.5D)), BlockingDeclarations.CUE_MOMENTUM_BASH,
          FxArgs.builder().integer("phase", PHASE_WALL).vector("dir", dir).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
          (FxEmitter fx) -> fx
              .dustBurst(SkillMaterial.BLOCKING_SLATE, 5, 0.3D, 0.7F)
              .sound(Sounds.BLOCK_ANVIL_LAND, 0.35F, 0.6F));
      GuardFx.packCard(this, missile.location().add(0D, missile.height() * 0.5D, 0D), p, PackLook.IMPACT,
          SkillMaterial.KINETICS_IMPACT, 1.2D, GuardFx.facing(dir), 5, (PlayerRef viewer) -> true);
      return true;
    }
    for (EntityRef entity : missile.world().entitiesIn(next.expand(c.contactReach),
        (EntityRef candidate) -> candidate instanceof LivingRef && !struck.contains(candidate.uuid()))) {
      LivingRef hit = (LivingRef) entity;
      if (hit.isDead() || !hit.isValid() || !bowlable(p, hit)) {
        continue;
      }
      struck.add(hit.uuid());
      AbilityDamage.deal(hit, impact, p);
      hit.addEffect(EffectInstance.of(SLOWNESS, c.knockdownTicks, c.knockdownAmplifier));
      hit.setVelocity(hit.velocity().add(v.withY(0D).normalize().multiply(c.bowlKnockback)).withY(c.bowlLift));
      GuardFx.cue(this, hit, BlockingDeclarations.CUE_MOMENTUM_BASH, FxArgs.builder().integer("phase", PHASE_BOWL).build(),
          FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.particle(Particles.CLOUD, 4, 0D, 0.2D, 0D, 0.3D, 0.02D));
    }
    return false;
  }

  /** Whether the missile may bowl this creature over: one you may harm, never a pet, golem or other claimed creature. */
  private boolean bowlable(PlayerRef p, LivingRef hit) {
    return TargetRules.harmable(this, p, hit) && !isProtectedFriendly(p, hit)
        && (hit instanceof PlayerRef || !TargetRules.claimed(hit));
  }

  private static boolean solidIn(WorldRef world, Box box) {
    int minY = (int) Math.floor(box.minY() + FLOOR_CLEARANCE);
    for (int x = (int) Math.floor(box.minX()); x <= (int) Math.floor(box.maxX()); x++) {
      for (int y = minY; y <= (int) Math.floor(box.maxY()); y++) {
        for (int z = (int) Math.floor(box.minZ()); z <= (int) Math.floor(box.maxZ()); z++) {
          if (world.blockAt(x, y, z).isSolid()) {
            return true;
          }
        }
      }
    }
    return false;
  }

  private record Flight(AtomicReference<TaskHandle> handle) {
    void cancel() {
      TaskHandle running = handle.get();
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("Your bashes deal more damage and knockback the faster you move, and the creature flies off and hurts itself and what it hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bonus damage per block per second of your speed at levels 1, 2 and 3.", impact = "Higher values make running bashes hit harder.")
    double[] damagePerSpeedByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Most bonus damage one bash gains.", impact = "Higher values let the fastest bashes hit harder.")
    double maxBonus = 12D;
    @ConfigDoc(value = "Most bonus damage one bash gains against a player.", impact = "Higher values hit players harder.")
    double playerMaxBonus = 4D;
    @ConfigDoc(value = "Slowest speed that adds anything, in blocks per second.", impact = "Higher values need a faster run.")
    double minSpeed = 1D;
    @ConfigDoc(value = "Throw speed per block per second of your speed, in blocks per tick.", impact = "Higher values throw creatures farther.")
    double throwPerSpeed = 0.06D;
    @ConfigDoc(value = "Fastest throw, in blocks per tick.", impact = "Higher values let the fastest bashes throw farther.")
    double maxThrowSpeed = 1D;
    @ConfigDoc(value = "Upward speed of the throw.", impact = "Higher values lift creatures off the ground more.")
    double throwLift = 0.25D;
    @ConfigDoc(value = "Longest the thrown creature flies as a missile, in ticks.", impact = "Higher values let it hit more on the way.")
    int flightTicks = 20;
    @ConfigDoc(value = "Slowest level speed that still counts as flight, in blocks per tick.", impact = "Higher values end the flight sooner.")
    double minFlightSpeed = 0.08D;
    @ConfigDoc(value = "Impact damage per block per second of the missile's speed, to itself on a wall and to each creature it hits.", impact = "Higher values make impacts hurt more.")
    double impactPerSpeed = 1D;
    @ConfigDoc(value = "Most damage one impact deals.", impact = "Higher values let the fastest missiles hurt more.")
    double maxImpactDamage = 12D;
    @ConfigDoc(value = "Extra reach round the missile in which it hits creatures, in blocks.", impact = "Higher values bowl over creatures it only grazes.")
    double contactReach = 0.2D;
    @ConfigDoc(value = "Ticks of Slowness on a creature the missile bowls over.", impact = "Higher values keep it down longer.")
    int knockdownTicks = 30;
    @ConfigDoc(value = "Slowness amplifier on a creature the missile bowls over; 3 is Slowness IV.", impact = "Higher values pin it harder.")
    int knockdownAmplifier = 3;
    @ConfigDoc(value = "Push on a creature the missile bowls over, in blocks per tick.", impact = "Higher values knock it farther.")
    double bowlKnockback = 0.5D;
    @ConfigDoc(value = "Upward push on a creature the missile bowls over.", impact = "Higher values tip it off its feet more.")
    double bowlLift = 0.2D;
  }
}
