package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * Kinetics leading Golemancy, third ability: Windburst from your smash throws your golems at the creature nearest
 * each, and a golem that lands on one deals part of the smash.
 */
public final class GolemCatapult extends PairAbility<GolemCatapult.Config> {
  private static final double TUMBLE_DEGREES = 18D;
  private static final double BODY_GRAVITY = 0.08D;
  private static final Id CUE_LAUNCH = Id.adapt("kinetics/golem_launch");
  private static final Id CUE_LAND = Id.adapt("kinetics/golem_land");
  public GolemCatapult(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("jack_o_lantern"));
    requires(KineticsWindburst.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemsByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0 && KineticsKit.learned(KineticsWindburst.ID, p) > 0
        && p.fallDistance() >= getConfig().minFallDistance) {
      fire(p, e.target(), p.location(), false, (double) p.fallDistance());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Double fall = context(Double.class);
    List<MobRef> golems = LanceRally.golems(p, getConfig().radius, byLevel(getConfig().golemsByLevel, use.level()));
    if (fall == null || golems.isEmpty()) {
      return Outcome.MISSED;
    }
    double damage = smashDamage(fall) * byLevel(getConfig().shareByLevel, use.level());
    int thrown = 0;
    for (MobRef golem : golems) {
      List<LivingRef> foes = KineticsKit.foes(this, p, golem.location(), getConfig().throwRange, KineticsKit.MAX_CREATURES);
      foes.removeIf((LivingRef foe) -> GolemancyRuntime.handle(foe).map((GolemHandle handle) -> p.uuid().equals(handle.owner()))
          .orElse(Boolean.FALSE));
      LivingRef foe = KineticsKit.nearest(foes, golem.location(), null);
      if (foe == null) {
        continue;
      }
      Vec3 toward = foe.location().position().subtract(golem.location().position()).withY(0D);
      double distance = toward.length();
      Vec3 flat = distance < 1.0E-6D ? new Vec3(0D, 0D, 0D) : toward.normalize();
      Vec3 launch = flat.multiply(Math.min(getConfig().maxLaunch, 0.25D + (distance * 0.12D))).withY(getConfig().lift);
      AccentPort.current().play(golem, AccentPort.Accent.ARMS_RAISED);
      cue(golem, KineticsKit.cue(CUE_LAUNCH, this), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
      boolean flying = ThrownPort.current().available() && ThrownPort.current().throwEntity(p, golem, launch,
          ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM).spin(TUMBLE_DEGREES).gravity(BODY_GRAVITY)
              .lifetimeTicks(getConfig().landingTicks * 3)
              .onHit((ThrownHit hit) -> AdaptApi.scheduler().runEntity(golem, () -> land(p, golem, foe, damage)))
              .build()).isPresent();
      if (!flying) {
        golem.setVelocity(launch);
        AdaptApi.scheduler().runEntity(golem, () -> land(p, golem, foe, damage), getConfig().landingTicks);
      }
      thrown++;
    }
    return thrown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private void land(PlayerRef p, MobRef golem, LivingRef foe, double damage) {
    if (!golem.isValid() || !foe.isValid() || foe.isDead() || !p.isOnline()
        || golem.location().distance(foe.location()) > getConfig().landingReach) {
      return;
    }
    foe.damage(damage, p);
    ShockPort.current().shock(foe.location(), new ShockSpec(getConfig().landingReach + 1D, 0.5D, 4, p));
    cue(foe.location(), KineticsKit.cue(CUE_LAND, this), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.particle(Particles.EXPLOSION, 1, 0, 0, 0, 0, 0));
  }

  /** A vanilla mace smash's damage after {@code fall} blocks: 6, plus 4 a block for 3, 2 a block for 5, then 1. */
  static double smashDamage(double fall) {
    double first = Math.min(3D, fall);
    double second = Math.min(5D, Math.max(0D, fall - 3D));
    double rest = Math.max(0D, fall - 8D);
    return 6D + (first * 4D) + (second * 2D) + rest;
  }

  @ConfigDescription("Windburst from your smash throws your golems too, and a golem that lands on a creature deals part of the smash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Golems thrown at levels 1, 2 and 3.", impact = "Higher values throw more of your golems.")
    int[] golemsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of the smash a landing golem deals at levels 1, 2 and 3.", impact = "Higher values make golem landings hurt more.")
    double[] shareByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Reach of the burst to your golems, in blocks; matches Windburst.", impact = "Higher values throw golems farther away.")
    double radius = 5D;
    @ConfigDoc(value = "Reach from each golem to the creature it is thrown at, in blocks.", impact = "Higher values aim at creatures farther off.")
    double throwRange = 10D;
    @ConfigDoc(value = "Least fall distance for Windburst to throw golems, in blocks.", impact = "Higher values need a higher drop.")
    double minFallDistance = 3D;
    @ConfigDoc(value = "Fastest throw speed, in blocks per tick.", impact = "Higher values throw golems farther.")
    double maxLaunch = 1.4D;
    @ConfigDoc(value = "Upward speed of a throw, in blocks per tick.", impact = "Higher values give a higher arc.")
    double lift = 0.5D;
    @ConfigDoc(value = "Ticks after the throw that the landing is checked.", impact = "Higher values wait longer for the landing.")
    int landingTicks = 15;
    @ConfigDoc(value = "How close the golem must land to the creature, in blocks.", impact = "Higher values make landings count from farther off.")
    double landingReach = 2.5D;
  }
}
