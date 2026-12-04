package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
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
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Hunter leading Ranged, third ability: while you hold Apex Predator, which stands in for Big Game Hunter, ravagers,
 * wardens and other big game take extra damage from your arrows too.
 */
public final class LongGame extends PairAbility<LongGame.Config> {
  public LongGame(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
    requires(ApexPredator.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().bigGameBonus * byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.ProjectileContext shot = resolveProjectileContext(e);
    if (shot != null && HunterBigGameHunter.isLargeQuarry(shot.target()) && HunterKit.apex(shot.attacker()) != null) {
      fire(shot.attacker(), shot.target(), null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + (getConfig().bigGameBonus * byLevel(getConfig().shareByLevel, use.level()))));
    cue(e.entity().location().add(0D, e.entity().height() * 0.6D, 0D), new FxCue(HunterPairCues.LONG_GAME, FxArgs.builder().vector("direction", e.damager().velocity()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Big game takes extra damage from your arrows while you hold Apex Predator.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Full bonus on big game, as Big Game Hunter gives in melee at its top level. 0.6 is 60%.", impact = "Higher values make arrows hit big game harder.")
    double bigGameBonus = 0.6D;
    @ConfigDoc(value = "Share of the full bonus at levels 1, 2 and 3.", impact = "Higher values carry more of it to arrows.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
  }
}
