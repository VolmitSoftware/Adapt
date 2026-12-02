package art.arcane.adapt.content.mutation.pairs.kinetics;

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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/** Kinetics leading Taming, first ability: a smash throws your pets at the nearest enemy; from level 2 they land with a burst. */
public final class PackLaunch extends PairAbility<PackLaunch.Config> {
  private static final Id CUE_LAUNCH = Id.adapt("kinetics/pack_launch");
  private static final Id CUE_LAND = Id.adapt("kinetics/pack_land");
  public PackLaunch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().petsByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().petRange, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    List<LivingRef> pets = KineticsKit.pets(p, p.location(), getConfig().petRange, byLevel(getConfig().petsByLevel, use.level()));
    if (pets.isEmpty()) {
      return Outcome.MISSED;
    }
    List<LivingRef> foes = KineticsKit.foes(this, p, p.location(), getConfig().enemyRange, KineticsKit.MAX_CREATURES);
    if (foes.isEmpty()) {
      return Outcome.MISSED;
    }
    boolean burst = use.level() >= 2;
    for (LivingRef pet : pets) {
      LivingRef foe = KineticsKit.nearest(foes, pet.location(), null);
      if (foe == null) {
        continue;
      }
      Vec3 toward = foe.location().position().subtract(pet.location().position()).withY(0D);
      double distance = toward.length();
      Vec3 flat = distance < 1.0E-6D ? new Vec3(0D, 0D, 0D) : toward.normalize();
      pet.setVelocity(flat.multiply(Math.min(getConfig().maxLaunch, 0.25D + (distance * 0.12D))).withY(getConfig().lift));
      cue(pet, KineticsKit.cue(CUE_LAUNCH, this), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
      if (burst) {
        AdaptApi.scheduler().runEntity(pet, () -> landingBurst(p, pet), getConfig().burstDelayTicks);
      }
    }
    return Outcome.INSTANT;
  }

  private void landingBurst(PlayerRef p, LivingRef pet) {
    if (!pet.isValid() || pet.isDead() || !p.isOnline()) {
      return;
    }
    Loc at = pet.location();
    ShockPort.current().shock(at, new ShockSpec(getConfig().burstRadius, getConfig().burstForce, 5, p));
    for (LivingRef foe : KineticsKit.foes(this, p, at, getConfig().burstRadius, KineticsKit.MAX_CREATURES)) {
      Vec3 away = foe.location().position().subtract(at.position()).withY(0D);
      Vec3 push = away.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 0D) : away.normalize().multiply(getConfig().burstForce);
      foe.setVelocity(foe.velocity().multiply(0.2D).add(push.withY(0.25D)));
    }
    cue(at, KineticsKit.cue(CUE_LAND, this), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.particle(Particles.GUST, 1, 0, 0, 0, 0.1D, 0.02D));
  }

  @ConfigDescription("A mace smash throws your pets nearby toward the nearest enemy; from level 2 they land with a burst.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pets thrown at levels 1, 2 and 3.", impact = "Higher values send more of the pack.")
    int[] petsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Reach to your pets, in blocks.", impact = "Higher values throw pets from farther away.")
    double petRange = 6D;
    @ConfigDoc(value = "Reach to the enemy pets are thrown at, in blocks.", impact = "Higher values aim at enemies farther away.")
    double enemyRange = 12D;
    @ConfigDoc(value = "Fastest throw speed, in blocks per tick.", impact = "Higher values throw pets farther.")
    double maxLaunch = 1.4D;
    @ConfigDoc(value = "Upward speed of a throw, in blocks per tick.", impact = "Higher values give a higher arc.")
    double lift = 0.45D;
    @ConfigDoc(value = "Ticks after the throw that the landing burst goes off.", impact = "Higher values wait longer for the landing.")
    int burstDelayTicks = 12;
    @ConfigDoc(value = "Reach of the landing burst, in blocks.", impact = "Higher values push more mobs.")
    double burstRadius = 2.5D;
    @ConfigDoc(value = "Push of the landing burst.", impact = "Higher values throw mobs farther.")
    double burstForce = 0.6D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 10_000L};
    }
  }
}
