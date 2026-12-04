package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedIronFists;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Swords leading Unarmed, second ability: while Whetstone Ritual's sharpness runs, Iron Fists hits harder. */
public final class HonedKnuckles extends PairAbility<HonedKnuckles.Config> {
  public HonedKnuckles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
    requires(UnarmedIronFists.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.f(byLevel(getConfig().bonusByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }
    PlayerRef player = attack.attacker();
    SwordsWhetstoneRitual ritual = Honing.ritual();
    if (ritual == null || ItemKinds.isTool(player.inventory().mainHand()) || ItemKinds.isTool(player.inventory().offHand())
        || !ritual.sharpened(player) || SwordsKit.level(player, UnarmedIronFists.ID) <= 0) {
      return;
    }
    fire(player, null, e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + byLevel(getConfig().bonusByLevel, use.level()));
    SwordsWhetstoneRitual.glint(use.player(), 40, 1);
    cue(e.entity().location().add(0, 1, 0), new FxCue(SwordsPairCues.HONED_KNUCKLES, FxArgs.builder().vector("direction", use.player().location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter
        .particle(Particles.CRIT, 4, 0, 0, 0, 0.2D, 0.05D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("While Whetstone Ritual's sharpness runs, your Iron Fists hits deal extra damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage added to an Iron Fists hit at levels 1, 2 and 3.", impact = "Higher values make honed fists hit harder.")
    double[] bonusByLevel = {1D, 2D, 3D};
  }
}
