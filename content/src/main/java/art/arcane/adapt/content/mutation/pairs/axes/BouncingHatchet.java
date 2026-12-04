package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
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
import java.util.Comparator;

/**
 * Axes leading Kinetics, first ability: a thrown axe that hits a block bounces once into the nearest creature, and that
 * second hit throws it as Windburst does.
 */
public final class BouncingHatchet extends PairAbility<BouncingHatchet.Config> {
  public BouncingHatchet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_ball"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/bouncing_hatchet"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().seekByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().throwByLevel, level), 0), 2);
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
    if (impact.hitBlock() == null || impact.hitEntity() != null || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, impact.at(), false, impact);
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact ball = context(AxesKit.Impact.class);
    Loc impact = use.at();
    PlayerRef player = use.player();
    if (ball == null || impact == null) {
      return Outcome.MISSED;
    }
    double seek = byLevel(getConfig().seekByLevel, use.level());
    LivingRef target = AxesKit.around(player, impact, seek).stream()
        .filter((LivingRef candidate) -> canDamageTarget(player, candidate))
        .min(Comparator.comparingDouble((LivingRef candidate) -> candidate.location().distanceSquared(impact)))
        .orElse(null);
    if (target == null) {
      return Outcome.MISSED;
    }
    double damage = AxeThrow.meleeBaseDamage(ball.axeType()) * getConfig().bounceDamageShare;
    KineticsWindburst windburst = owned(KineticsWindburst.ID, KineticsWindburst.class);
    double force = (windburst == null || !windburst.isEnabled() ? getConfig().force
        : windburst.getForce(Math.max(1, AxesKit.level(player, windburst)))) * byLevel(getConfig().throwByLevel, use.level());
    Vec3 away = target.location().position().subtract(impact.position());
    Vec3 flat = new Vec3(away.x(), 0D, away.z());
    Vec3 push = (flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 0D) : flat.normalize().multiply(force))
        .add(0D, force * getConfig().lift, 0D);
    Loc aim = target.location().add(0D, target.height() * 0.5D, 0D);
    if (ball.flying() != null && ball.flying().active() && ball.flying().redirect(target)) {
      AdaptApi.scheduler().runEntity(target, () -> {
        AbilityDamage.deal(target, damage, player);
        target.setVelocity(target.velocity().add(push));
        AxesKit.cue(this, aim, AxesDeclarations.CUE_WIND_RING, FxArgs.EMPTY, FxPriority.COMBAT, player, () -> {
        });
      }, Math.max(1, (int) Math.ceil(impact.distance(aim) / 1.2D)));
      return Outcome.INSTANT;
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      AbilityDamage.deal(target, damage, player);
      target.setVelocity(target.velocity().add(push));
    });
    AxesKit.cue(this, impact, AxesDeclarations.CUE_BOUNCE, FxArgs.builder()
            .number("x", aim.x() - impact.x()).number("y", aim.y() - impact.y()).number("z", aim.z() - impact.z()).build(),
        FxPriority.COMBAT, player, () -> {
          GearRigs.streak(this, impact, target.location().add(0D, target.height() * 0.5D, 0D).position(), GearRigs.STEEL, 0.07D, 7,
              FxKind.AESTHETIC, player, GearRigs.FALLBACK);
          fx(impact, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_WIND_CHARGE_WIND_BURST, 0.7F, 1.2F);
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A thrown axe that hits a block bounces once into the nearest creature and throws it like Windburst.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the impact the bounce seeks a creature in, at levels 1, 2 and 3.", impact = "Higher values find farther targets.")
    double[] seekByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Share of Windburst's throw the bounce hit gives at levels 1, 2 and 3.", impact = "Higher values throw targets farther.")
    double[] throwByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of the axe's melee damage the bounce hit deals.", impact = "Higher values make the bounce hurt more.")
    double bounceDamageShare = 0.5D;
    @ConfigDoc(value = "Throw strength used when Windburst is not registered.", impact = "Higher values throw targets farther.")
    double force = 1.2D;
    @ConfigDoc(value = "Upward part of the throw, as a share of its strength.", impact = "Higher values throw targets higher.")
    double lift = 0.5D;
  }
}
