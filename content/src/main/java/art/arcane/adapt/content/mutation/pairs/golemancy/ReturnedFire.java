package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;

/** Golemancy leading Ranged, third ability: an arrow a Guardian golem takes for you is sent back into the shooter. */
public final class ReturnedFire extends PairAbility<ReturnedFire.Config> {
  private static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));

  public ReturnedFire(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dispenser"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().returnedByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef arrow) || !ARROWS.contains(arrow.type())) {
      return;
    }
    Golems.Hit hit = Golems.struck(e);
    if (hit == null || hit.other() instanceof PlayerRef || !Golems.runs(hit.golem(), GolemCoreType.GUARDIAN)
        || getActiveLevel(hit.owner()) <= 0 || e.damage() <= 0D) {
      return;
    }
    fire(hit.owner(), hit.other(), hit.body().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef shooter = use.target();
    if (e == null || shooter == null || shooter.isDead() || !(e.entity() instanceof MobRef golem)
        || !canPVE(use.player(), shooter)) {
      return Outcome.MISSED;
    }
    Loc from = golem.location();
    double reach = getConfig().maxRange;
    if (!from.sameWorld(shooter.location()) || from.distanceSquared(shooter.location()) > reach * reach) {
      return Outcome.MISSED;
    }
    double damage = e.damage() * byLevel(getConfig().returnedByLevel, use.level());
    AdaptApi.scheduler().runEntity(shooter, () -> shooter.damage(damage, golem));
    if (!Golems.shot(golem, shooter.location().add(0, shooter.height() * 0.5D, 0), AdaptParticles.ARROW_WAKE.type())) {
      Vec3 path = shooter.location().position().subtract(from.position());
      fx(from.add(0, golem.height() * 0.7D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, use.player())
          .line(Particles.CRIT, path.x(), path.y(), path.z(), 12);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("An arrow a Guardian golem takes for you is sent back into the shooter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the arrow's damage the shooter takes back, at levels 1, 2 and 3.", impact = "Higher values punish archers harder.")
    double[] returnedByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Farthest shooter the golem can send an arrow back to, in blocks.", impact = "Higher values reach distant archers.")
    double maxRange = 32D;
  }
}
