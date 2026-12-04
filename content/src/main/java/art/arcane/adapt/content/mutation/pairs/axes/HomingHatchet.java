package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/** Axes leading Rift, first ability: a thrown axe comes back through the void and drags what it struck toward you. */
public final class HomingHatchet extends PairAbility<HomingHatchet.Config> {
  public HomingHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("end_rod"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/homing_hatchet"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().returnRangeByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().dragBlocksByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (getActiveLevel(player) <= 0 || !player.world().uid().equals(impact.at().world().uid())) {
      return;
    }
    LivingRef struck = impact.hitEntity() instanceof LivingRef living && canDamageTarget(player, living) ? living : null;
    fire(player, struck, impact.at(), false, impact);
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact e = context(AxesKit.Impact.class);
    PlayerRef player = use.player();
    Loc impact = use.at();
    double range = byLevel(getConfig().returnRangeByLevel, use.level());
    if (e == null || impact == null || impact.distanceSquared(player.location()) > range * range
        || !AxesKit.recall(player, e.axe())) {
      return Outcome.MISSED;
    }
    LivingRef target = use.target();
    if (target != null) {
      double speed = byLevel(getConfig().dragBlocksByLevel, use.level()) * getConfig().velocityPerBlock;
      AdaptApi.scheduler().runEntity(target, () -> drag(player, target, speed), 1L);
      AxesKit.cue(this, target, AxesDeclarations.CUE_VOID_TRAIL, FxArgs.EMPTY, FxPriority.COMBAT, player,
          () -> fx(target.location().add(0D, target.height() * 0.5D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
              .burst(Particles.PORTAL, 16, 0.4D));
    }
    Loc eye = player.eyeLocation();
    AxesKit.cue(this, impact, AxesDeclarations.CUE_HOMING_TEAR, FxArgs.builder()
            .number("x", eye.x() - impact.x()).number("y", eye.y() - impact.y()).number("z", eye.z() - impact.z()).build(),
        FxPriority.TRANSITION, player, () -> fx(player.eyeLocation(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
            .burst(Particles.PORTAL, 10, 0.3D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.5F, 1.4F));
    return Outcome.INSTANT;
  }

  /** Runs a tick after the hit, so the throw's own knockback does not overwrite the pull. */
  private void drag(PlayerRef player, LivingRef target, double speed) {
    if (!target.isValid() || target.isDead() || !player.isOnline() || !player.world().uid().equals(target.world().uid())) {
      return;
    }
    Vec3 toward = player.location().position().subtract(target.location().position());
    if (toward.lengthSquared() > 1.0E-6D) {
      target.setVelocity(toward.normalize().multiply(speed).add(0D, getConfig().lift, 0D));
    }
  }

  @ConfigDescription("A thrown axe returns through the void when it hits and drags what it struck toward you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a hit may be from you for the axe to come back, in blocks, at levels 1, 2 and 3.", impact = "Higher values bring back longer throws.")
    double[] returnRangeByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Blocks a struck creature is dragged toward you at levels 1, 2 and 3.", impact = "Higher values pull targets closer.")
    double[] dragBlocksByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Launch speed per block of drag, in blocks per tick.", impact = "Raise it if targets fall short of the drag distance.")
    double velocityPerBlock = 0.22D;
    @ConfigDoc(value = "Upward speed added to the drag so targets clear the ground.", impact = "Higher values lift dragged targets more.")
    double lift = 0.2D;
  }
}
