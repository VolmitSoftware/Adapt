package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.ranged.RangedLungeShot;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;


/** Axes leading Ranged, second ability: an axe thrown in midair pushes you backward as Lunge Shot does. */
public final class RecoilThrow extends PairAbility<RecoilThrow.Config> {
  private final Set<UUID> split = ConcurrentHashMap.newKeySet();

  public RecoilThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crossbow"));
    requires(Worldsplitter.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().pushShareByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().splits, level), 2);
    statLore(v, Format.pc(byLevel(getConfig().splitShare, level), 0), 3);
  }

  /** Use the real hit amount. Secondary damage has no projectile and cannot split again. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent hit) {
    if (!(hit.damager() instanceof ProjectileRef arrow) || !arrow.has(EntityTrait.ARROW) || AxesKit.isThrownAxe(arrow)
        || !(arrow.shooter() instanceof PlayerRef player) || !(hit.entity() instanceof LivingRef primary)
        || hit.damage() <= 0D || !eligible(player, primary)) {
      return;
    }
    int cap = AxesKit.sunderCap(player);
    if (cap <= 0) {
      return;
    }
    boolean full = AxesKit.sunderStacks(player, primary) >= cap;
    AxesKit.addSunder(player, primary, 1);
    if (!full || !split.add(arrow.uuid())) {
      return;
    }
    UUID id = arrow.uuid();
    if (!AdaptApi.scheduler().runGlobal(() -> split.remove(id), 1200L)) {
      split.remove(id);
      return;
    }
    Vec3 direction = arrow.velocity();
    if (direction.lengthSquared() < 1.0E-6D) {
      direction = primary.location().position().subtract(player.location().position());
    }
    if (direction.lengthSquared() < 1.0E-6D) {
      return;
    }
    Vec3 forward = direction.normalize();
    int level = getActiveLevel(player);
    int left = byLevel(getConfig().splits, level);
    for (LivingRef side : AxesKit.around(player, primary.location(), getConfig().reach)) {
      if (left <= 0) {
        break;
      }
      Vec3 line = side.location().position().subtract(primary.location().position());
      if (line.lengthSquared() < 1.0E-6D || forward.dot(line.normalize()) < Math.cos(Math.toRadians(30D))
          || !primary.hasLineOfSight(side) || !eligible(player, side)) {
        continue;
      }
      AxesKit.addSunder(player, side, 1);
      AbilityDamage.deal(side, hit.damage() * byLevel(getConfig().splitShare, level), player);
      fx(primary.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .particle(Particles.CRIT, 0, line.x(), line.y(), line.z(), 0.2D, 0D);
      left--;
    }
  }

  private boolean eligible(PlayerRef player, LivingRef target) {
    return !target.isDead() && !TargetRules.claimed(target) && !TargetRules.isBoss(target)
        && getActiveDamageLevel(player, target) > 0 && !Mutations.farmed(player, target)
        && TargetRules.harmable(this, player, target);
  }

  @Override
  public void unregister() {
    split.clear();
    super.unregister();
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (player.isOnGround() || getActiveLevel(player) <= 0) {
      return;
    }
    if (AxesKit.justThrown(player) != null) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double push = push(player, use.level());
    Vec3 look = player.eyeLocation().direction().normalize();
    player.setVelocity(player.velocity().subtract(look.multiply(push)));
    cue(player.location().add(0D, 1D, 0D), new FxCue(AxesDeclarations.CUE_RECOIL_PUFF,
            FxArgs.builder().vector("direction", look.multiply(-1D)).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> GearRigs.halo(this, player.location().add(0D, 1D, 0D).add(look.multiply(-0.6D)), look, 0.2D, 0.7D, GearRigs.CLOUD,
            7, FxKind.AESTHETIC, player, GearRigs.FALLBACK));
    return Outcome.INSTANT;
  }

  private double push(PlayerRef player, int level) {
    RangedLungeShot lunge = owned(RangedLungeShot.ID, RangedLungeShot.class);
    return (lunge == null || !lunge.isEnabled() ? getConfig().push
        : lunge.getSpeed(lunge.getLevelPercent(Math.max(1, AxesKit.level(player, lunge)))))
        * byLevel(getConfig().pushShareByLevel, level);
  }

  @ConfigDescription("An axe thrown in midair pushes you backward as Lunge Shot does.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Lunge Shot's push at levels 1, 2 and 3.", impact = "Higher values throw you back farther.")
    double[] pushShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Push in blocks per tick when Lunge Shot is not registered.", impact = "Higher values throw you back farther.")
    double push = 1D;
    @ConfigDoc(value = "Additional targets behind fully sundered prey.", impact = "Higher values strike more enemies.")
    int[] splits = {2, 3, 4};
    @ConfigDoc(value = "Fraction of the arrow hit each secondary target takes.", impact = "Higher values increase damage.")
    double[] splitShare = {0.5D, 0.7D, 0.9D};
    @ConfigDoc(value = "Maximum distance behind the first target, in blocks.", impact = "Higher values extend the split.")
    double reach = 8D;
  }
}
