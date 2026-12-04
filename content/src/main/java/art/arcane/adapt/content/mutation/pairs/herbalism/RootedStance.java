package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismRootedFooting;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.value.Id;

/** Herbalism leading Swords, third ability: with a sword drawn, Rooted Footing's ground resists knockback. */
public final class RootedStance extends PairAbility<RootedStance.Config> {
  public RootedStance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    requires(HerbalismRootedFooting.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().resistanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !ItemKinds.isSword(player.inventory().mainHand()) || !HerbalismParts.onSoil(player)
        || HerbalismParts.level(HerbalismRootedFooting.ID, player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityKnockbackEvent e = context(EntityKnockbackEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setKnockback(e.knockback().multiply(1D - byLevel(getConfig().resistanceByLevel, use.level())));
    PlayerRef player = use.player();
    HerbalismFidelity.layer(player, "root_tendrils", null, 20);
    HerbalismFidelity.cue(this, player.location(), "stance_brace", FxArgs.builder().vector("direction", player.location().direction()).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.COMPOSTER, 4, 0, 0.1D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("With a sword in hand on grass, moss or farmland you resist knockback.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of knockback taken away at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values keep you planted more firmly.")
    double[] resistanceByLevel = {0.2D, 0.35D, 0.5D};
  }
}
