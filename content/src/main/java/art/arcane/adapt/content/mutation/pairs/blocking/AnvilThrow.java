package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.golemancy.GolemLeap;
import art.arcane.adapt.content.adaptation.golemancy.GolemWorkMotion;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Blocking leading Golemancy, third ability: a landed bash throws the mob toward your nearest combat golem instead of
 * away from you. The golem catches it and slams it into the ground.
 */
public final class AnvilThrow extends ShieldAbility<AnvilThrow.Config> {
  private static final Id DIRT = Id.minecraft("dirt");

  public AnvilThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chipped_anvil"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().throwBlocksByLevel, level), 0), 1);
    statLore(v, "x" + Format.f(byLevel(getConfig().slamMultiplierByLevel, level), 1) + " golem attack", 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    fire(striker, target, null, false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    Config c = getConfig();
    if (target == null || target instanceof PlayerRef || !target.isValid() || target.isDead() || TargetRules.isBoss(target)
        || !canDamageTarget(p, target)) {
      return Outcome.MISSED;
    }
    GolemHandle golem = OwnedGolems.nearest(p, target.location(), c.golemRange, BulwarkGolem::combatant);
    MobRef body = golem == null ? null : golem.entity();
    if (body == null || !body.isValid() || !body.location().sameWorld(target.location())) {
      return Outcome.MISSED;
    }
    Vec3 line = body.location().position().subtract(target.location().position()).withY(0D);
    if (line.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    Vec3 dir = line.normalize();
    Vec3 start = target.location().position();
    double blocks = Math.min(byLevel(c.throwBlocksByLevel, use.level()), line.length() + c.catchReach);
    BlockHit wall = target.world().rayTraceBlockHit(start.add(0D, target.height() * 0.5D, 0D), dir, blocks + c.wallMargin, false);
    if (wall != null) {
      blocks = Math.max(0D, wall.position().subtract(start.add(0D, target.height() * 0.5D, 0D)).length() - c.wallMargin);
    }
    if (blocks < c.minThrowBlocks) {
      return Outcome.MISSED;
    }
    target.setVelocity(dir.multiply(blocks / c.blocksPerSpeed).withY(c.throwLift));
    Vec3 landing = start.add(dir.multiply(blocks));
    callGolem(golem, landing);
    Id ground = GearRigs.ground(target.location(), DIRT);
    cue(p, target, body, ground, false, start);
    track(p, target, body, ground, byLevel(c.slamMultiplierByLevel, use.level()), start);
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** A golem too far to catch the mob where it lands leaps to the landing spot. */
  private void callGolem(GolemHandle golem, Vec3 landing) {
    MobRef body = golem.entity();
    Config c = getConfig();
    if (body.location().position().subtract(landing).withY(0D).length() <= c.catchReach) {
      return;
    }
    Loc to = Loc.of(body.location().world(), landing);
    AdaptApi.scheduler().runEntity(body, () -> {
      if (body.isValid() && !GolemLeap.leap(golem, to, c.leapApex, (GolemHandle landed) -> {
      })) {
        body.pathTo(to, c.pathSpeed);
      }
    });
  }

  /** Watches the thrown mob each tick and slams it the moment it comes within the golem's reach. */
  private void track(PlayerRef p, LivingRef target, MobRef body, Id ground, double multiplier, Vec3 start) {
    Config c = getConfig();
    AtomicInteger age = new AtomicInteger();
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    task.set(AdaptApi.scheduler().repeatEntity(target, () -> {
      int now = age.incrementAndGet();
      TaskHandle handle = task.get();
      boolean gone = !target.isValid() || target.isDead() || !body.isValid();
      boolean caught = !gone && target.location().distance(body.location()) <= c.catchReach + (body.height() * 0.5D);
      if (caught) {
        slam(p, target, body, ground, multiplier, start);
      }
      if ((gone || caught || now >= c.trackTicks) && handle != null) {
        handle.cancel();
      }
    }, 1L, 1L, () -> {
    }));
  }

  private void slam(PlayerRef p, LivingRef target, MobRef body, Id ground, double multiplier, Vec3 start) {
    Config c = getConfig();
    if (!canDamageTarget(p, target)) {
      return;
    }
    double attack = body.attributeValue(Attributes.ATTACK_DAMAGE);
    GolemWorkMotion.pose(body, target.location());
    AbilityDamage.deal(target, (Double.isNaN(attack) ? c.fallbackAttack : attack) * multiplier, body);
    target.setVelocity(target.velocity().withY(c.slamLaunch));
    cue(p, target, body, ground, true, start);
  }

  private void cue(PlayerRef p, LivingRef target, MobRef body, Id ground, boolean slam, Vec3 from) {
    GolemBody kind = GolemBody.of(body).orElse(GolemBody.IRON);
    GuardFx.cue(this, (EntityRef) target, BlockingDeclarations.CUE_ANVIL_THROW, FxArgs.builder().entity("golem", body.uuid())
            .id("body", Id.adapt(kind.name().toLowerCase(Locale.ROOT))).id("ground", ground).flag("slam", slam)
            .vector("from", from).build(), FxPriority.COMBAT, p,
        (FxEmitter emitter) -> {
          if (slam) {
            emitter.particle(GuardFx.crack(ground), 6, 0D, 0.1D, 0D, 0.4D, 0.1D)
                .particle(Particles.SWEEP_ATTACK, 1, 0D, 0.2D, 0D, 0D, 0D)
                .sound(Sounds.BLOCK_ANVIL_LAND, 0.4F, 1.4F);
          } else {
            emitter.particle(Particles.CLOUD, 4, 0D, 0.3D, 0D, 0.25D, 0.02D).sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.5F, 1.2F);
          }
        });
  }

  @ConfigDescription("A landed bash throws the mob toward your nearest combat golem, which catches it and slams it down.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from the bashed mob the golem may stand, at any level.", impact = "Higher values let the golem stand farther off.")
    double golemRange = 24D;
    @ConfigDoc(value = "How far the mob is thrown at levels 1, 2 and 3, in blocks.", impact = "Higher values throw it farther.")
    double[] throwBlocksByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "The golem's attack damage times this is the slam, at levels 1, 2 and 3.", impact = "Higher values make the slam hit harder.")
    double[] slamMultiplierByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Slam damage when the golem's attack damage cannot be read.", impact = "Higher values make the slam hit harder on such servers.")
    double fallbackAttack = 15D;
    @ConfigDoc(value = "Blocks from the golem within which it catches the mob.", impact = "Higher values catch the mob sooner.")
    double catchReach = 2.5D;
    @ConfigDoc(value = "Ticks the thrown mob is watched for a catch.", impact = "Higher values give a far golem time to arrive.")
    int trackTicks = 40;
    @ConfigDoc(value = "Blocks of clear room kept short of a wall in the mob's path.", impact = "Higher values stop the throw farther from walls.")
    double wallMargin = 0.6D;
    @ConfigDoc(value = "Shortest throw worth making, in blocks.", impact = "Higher values refuse throws that a wall cuts short.")
    double minThrowBlocks = 1D;
    @ConfigDoc(value = "Blocks of throw per point of launch speed on level ground.", impact = "Higher values throw farther for the same speed.")
    double blocksPerSpeed = 2.2D;
    @ConfigDoc(value = "Upward speed of the throw.", impact = "Higher values lift the mob higher in flight.")
    double throwLift = 0.3D;
    @ConfigDoc(value = "Upward speed the slam launches the mob at.", impact = "Higher values throw it higher.")
    double slamLaunch = 0.9D;
    @ConfigDoc(value = "How high a far golem's leap peaks above its higher end, in blocks.", impact = "Higher values leap higher and take longer.")
    double leapApex = 1.5D;
    @ConfigDoc(value = "Walking speed of a far golem whose leap is refused.", impact = "Higher values close the gap faster.")
    double pathSpeed = 1.2D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
