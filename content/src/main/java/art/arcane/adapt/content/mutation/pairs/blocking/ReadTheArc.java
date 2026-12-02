package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Blocking leading Ranged, third ability: with your shield up you see the path of shots coming at you, and the parry
 * window is wider against them.
 */
public final class ReadTheArc extends ShieldAbility<ReadTheArc.Config> {
  public ReadTheArc(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glowstone_dust"), Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().windowFactorByLevel, level), 2), 1);
  }

  @Override
  protected long parryWindowMillis(PlayerRef defender, EntityDamageByEntityEvent hit) {
    double factor = hit.damager() instanceof ProjectileRef ? byLevel(getConfig().windowFactorByLevel, getActiveLevel(defender)) : 1D;
    return Math.round(PARRY_WINDOW_MILLIS * factor);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (hit.damager() instanceof ProjectileRef) {
      fire(defender, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    cue(p.eyeLocation(), new FxCue(BlockingDeclarations.CUE_READ_FOCUS, FxArgs.builder().vector("direction", p.eyeLocation().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback.burst(Particles.END_ROD, 6, 0.2D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef shot = e.projectile();
    if (!(shot.shooter() instanceof LivingRef shooter) || shooter instanceof PlayerRef) {
      return;
    }
    double reach = getConfig().previewRange;
    Vec3 flight = shot.velocity();
    if (flight.lengthSquared() < 1.0E-6D) {
      return;
    }
    Vec3 heading = flight.normalize();
    for (EntityRef near : shot.nearbyEntities(reach, reach, reach)) {
      if (near instanceof PlayerRef p && p.isBlocking() && BlockingShields.held(this, p) && getActiveLevel(p) > 0) {
        Vec3 to = p.eyeLocation().position().subtract(shot.location().position());
        if (to.lengthSquared() > 1.0E-6D && to.normalize().dot(heading) >= 0.95D) {
          FxAttach arc = Fx.attach(this, shot, new FxCue(BlockingDeclarations.CUE_ARC,
              FxArgs.builder().entity("viewer", p.uuid()).build()), FxKind.FUNCTIONAL, p);
          if (arc.active()) {
            continue;
          }
          Loc eye = p.eyeLocation();
          GearRigs.streak(this, shot.location(), eye.position(), GearRigs.ROD, 0.05D, 6, FxKind.FUNCTIONAL, p,
              (PlayerRef viewer) -> viewer.uuid().equals(p.uuid()));
        }
      }
    }
  }

  @ConfigDescription("With your shield up you see shots coming at you, and the parry window is wider against them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Parry window against shots, as a multiple of the usual one, at levels 1, 2 and 3.", impact = "Higher values make shots easier to parry.")
    double[] windowFactorByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Blocks from a fired shot within which its path is shown to you.", impact = "Higher values warn you of farther shots.")
    double previewRange = 24D;
  }
}
