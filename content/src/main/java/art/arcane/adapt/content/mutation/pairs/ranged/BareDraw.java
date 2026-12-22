package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.Momentum;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Unarmed, third ability: fighting with no armor on, as Glass Cannon does, grows the heavy damage bonus
 * your arrows carry from Heavy Draw, or from Stormshot once Ranged is mutated.
 */
public final class BareDraw extends PairAbility<BareDraw.Config> {
  public BareDraw(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusGrowthByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.damager() instanceof ProjectileRef arrow) || !(e.entity() instanceof LivingRef target)
        || getActiveLevel(player) <= 0 || !TargetRules.harmable(this, player, target)) {
      return;
    }
    if (closeShot(player, target, arrow) || (ArrowShots.heavyBonus(arrow) > 0D && getArmorValue(player) <= 0D)) {
      fire(player, target, target.location(), false, e);
    }
  }

  private boolean closeShot(PlayerRef player, LivingRef target, ProjectileRef arrow) {
    return CHARGED.has(arrow) && player.inventory().offHand().isEmpty() && player.location().sameWorld(target.location())
        && player.location().distance(target.location()) <= getConfig().reach && TargetRules.movable(player, target);
  }

  private static final ProjectileMemo<Boolean> CHARGED = ProjectileMemo.create();

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void rememberDraw(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player != null && ArrowShots.fullDraw(e) && getActiveLevel(player) > 0) {
      CHARGED.set(ArrowShots.arrow(e), true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.damager() instanceof ProjectileRef arrow)) {
      return Outcome.MISSED;
    }
    double bonus = getArmorValue(use.player()) <= 0D ? ArrowShots.heavyBonus(arrow) : 0D;
    LivingRef target = use.target();
    if (target != null && closeShot(use.player(), target, arrow)) {
      e.setDamage(e.damage() + byLevel(getConfig().punchDamageByLevel, use.level()));
      Momentum.drive(this, use.player(), target, arrow.velocity(), getConfig().push, 0.4D);
    }
    e.setDamage(e.damage() * (1D + (bonus * byLevel(getConfig().bonusGrowthByLevel, use.level()))));
    cue(e.entity(), new FxCue(RangedPairCues.BARE_DRAW, FxArgs.builder().number("bonus", bonus).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Keep your off hand free to punch monsters back with a close full draw. Heavy Draw also hits harder without armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Range in blocks for a close punch shot.", impact = "Higher values reach farther.")
    double reach = 5D;
    @ConfigDoc(value = "Extra point blank damage with an empty off hand.", impact = "Higher values reward close combat.")
    double[] punchDamageByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Knockback applied by a point blank hit.", impact = "Higher values create more space.")
    double push = 1.4D;
    @ConfigDoc(value = "Launchers whose shots can charge this ability.", impact = "Add compatible bows to enable them.")
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Share of Heavy Draw's bonus added on top while unarmored, at levels 1, 2 and 3.", impact = "Higher values make bare heavy shots hit harder.")
    double[] bonusGrowthByLevel = {0.1D, 0.15D, 0.2D};
  }
}
