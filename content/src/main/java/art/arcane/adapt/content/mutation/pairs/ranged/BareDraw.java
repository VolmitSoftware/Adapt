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
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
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
    if (player == null || !(e.damager() instanceof ProjectileRef arrow) || ArrowShots.heavyBonus(arrow) <= 0D
        || getArmorValue(player) > 0D || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, e.entity(), e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.damager() instanceof ProjectileRef arrow)) {
      return Outcome.MISSED;
    }
    double bonus = ArrowShots.heavyBonus(arrow);
    e.setDamage(e.damage() * (1D + (bonus * byLevel(getConfig().bonusGrowthByLevel, use.level()))));
    cue(e.entity(), new FxCue(RangedPairCues.BARE_DRAW, FxArgs.builder().number("bonus", bonus).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("With no armor on, Heavy Draw's damage bonus grows.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Share of Heavy Draw's bonus added on top while unarmored, at levels 1, 2 and 3.", impact = "Higher values make bare heavy shots hit harder.")
    double[] bonusGrowthByLevel = {0.1D, 0.15D, 0.2D};
  }
}
