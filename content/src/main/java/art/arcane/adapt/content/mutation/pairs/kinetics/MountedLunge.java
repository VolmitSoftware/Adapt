package art.arcane.adapt.content.mutation.pairs.kinetics;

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
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityLungeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics leading Taming, second ability: a spear lunge on your own horse carries the horse with you. */
public final class MountedLunge extends PairAbility<MountedLunge.Config> {
  private static final double GROUND_CARRY = 2.2D;

  public MountedLunge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_horse_armor"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().dashBlocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityLungeEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || getActiveLevel(p) <= 0) {
      return;
    }
    EntityRef vehicle = p.vehicle();
    if (vehicle instanceof LivingRef mount && p.uuid().equals(mount.tameOwner())) {
      fire(p, mount, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef mount = use.target();
    Vec3 look = p.location().direction().withY(0D);
    if (mount == null || !mount.isValid() || look.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    Vec3 dash = look.normalize().multiply(byLevel(getConfig().dashBlocksByLevel, use.level()) / GROUND_CARRY);
    AdaptApi.scheduler().runEntity(mount, () -> {
      if (mount.isValid()) {
        mount.setVelocity(new Vec3(dash.x(), Math.max(0.1D, mount.velocity().y()), dash.z()));
      }
    });
    fx(mount.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p).particle(Particles.CLOUD, 8, 0, 0.2D, 0, 0.4D, 0.03D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A spear lunge while riding your own horse carries the horse along the dash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Dash length at levels 1, 2 and 3, in blocks.", impact = "Higher values carry the horse farther.")
    double[] dashBlocksByLevel = {4D, 6D, 8D};

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
