package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/** Hunter leading Unarmed, third ability: a bare-hand kill counts as a clean trophy kill. */
public final class CleanFist extends PairAbility<CleanFist.Config> {
  public CleanFist(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("skeleton_skull"));
    requires(StalkersTrail.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer != null && !(victim instanceof PlayerRef) && e.directDamager() == killer && getActiveLevel(killer) > 0
        && !ItemKinds.isMelee(killer.inventory().mainHand()) && HunterKit.stalkers(killer) != null
        && !HunterKit.cleanKill(e, killer)) {
      fire(killer, victim, null, Mutations.farmed(killer, victim), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null || !HunterKit.trophyRoll(e, use.player(), byLevel(getConfig().shareByLevel, use.level()), 1D)) {
      return Outcome.MISSED;
    }
    cue(e.entity().location().add(0D, e.entity().height() * 0.5D, 0D), FxCue.of(HunterPairCues.CLEAN_FIST), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A bare-hand kill counts as a clean trophy kill.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Stalker's Trail's trophy chance a bare-hand kill rolls at levels 1, 2 and 3.", impact = "Higher values bring in more trophies from brawling.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
  }
}
