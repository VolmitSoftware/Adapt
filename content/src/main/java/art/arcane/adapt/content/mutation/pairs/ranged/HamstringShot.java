package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Swords, second ability: a heavy arrow, from Heavy Draw or the Stormshot that stands in for it, that
 * hits a running target hamstrings it, slowing it as Hamstring does.
 */
public final class HamstringShot extends PairAbility<HamstringShot.Config> {
  public HamstringShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().slowTicksByLevel, level) * 50D, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.damager() instanceof ProjectileRef arrow) || ArrowShots.heavyBonus(arrow) <= 0D
        || !(e.entity() instanceof LivingRef target) || !running(target) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target) || !TargetRules.harmable(this, use.player(), target)) {
      return Outcome.MISSED;
    }
    AdaptAttributeService.get().applyTimed(target, getId().toString(), "hamstring", Attributes.MOVEMENT_SPEED,
        -getConfig().slow, AttributeOperation.ADD_MULTIPLIED_TOTAL, byLevel(getConfig().slowTicksByLevel, use.level()));
    if (!(target instanceof PlayerRef) && TargetRules.movable(use.player(), target)) {
      Vec3 movement = target.velocity();
      target.setVelocity(new Vec3(0D, Math.min(0D, movement.y()), 0D));
      Roots.apply(this, target, byLevel(getConfig().rootTicksByLevel, use.level()), use.player(), 0D);
    }
    use.player().addEffect(EffectInstance.of(Id.minecraft("speed"), byLevel(getConfig().slowTicksByLevel, use.level()), 1));
    if (target instanceof PlayerRef runner) {
      runner.setSprinting(false);
    }
    ArrowShots.layer(target, RangedFidelity.LAYER_LIMP, 0, byLevel(getConfig().slowTicksByLevel, use.level()));
    cue(target, FxCue.of(RangedPairCues.HAMSTRING_SHOT), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 4, 0.2D));
    return Outcome.INSTANT;
  }

  private boolean running(LivingRef target) {
    if (target instanceof PlayerRef runner && runner.isSprinting()) {
      return true;
    }
    Vec3 v = target.velocity();
    return Math.sqrt((v.x() * v.x()) + (v.z() * v.z())) >= getConfig().runSpeed;
  }

  @ConfigDescription("A heavy arrow steals a runner’s momentum. Monsters stop in their tracks, players lose their sprint, and you gain Speed II for the chase.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a heavy shot holds a running monster in place.", impact = "Longer holds make it easier to catch the runner.")
    int[] rootTicksByLevel = {15, 25, 35};
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Ticks the target is slowed at levels 1, 2 and 3.", impact = "Higher values slow it longer.")
    int[] slowTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Share of its speed the target loses.", impact = "Higher values slow it harder.")
    double slow = 0.45D;
    @ConfigDoc(value = "Horizontal speed, in blocks per tick, from which a target counts as running.", impact = "Lower values hamstring slower targets too.")
    double runSpeed = 0.14D;
  }
}
