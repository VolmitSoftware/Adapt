package art.arcane.adapt.content.mutation.pairs.hunter;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Hunter leading Discovery, second ability: the first kill of a species for Explorer's Luck, which keeps Field Notes'
 * species list, is a clean Stalker's Trail trophy kill with a better head chance.
 */
public final class FirstTrophy extends PairAbility<FirstTrophy.Config> {
  public FirstTrophy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
    requires(ExplorersLuck.ID, StalkersTrail.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().headMultiplierByLevel, level), 1) + "x", 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef killer = e.killer();
    if (killer == null || victim instanceof PlayerRef || GolemKillCredit.isGolemKill(victim) || getActiveLevel(killer) <= 0
        || HunterKit.level(killer, ExplorersLuck.ID) <= 0 || HunterKit.stalkers(killer) == null) {
      return;
    }
    PlayerProfile notes = getPlayer(killer);
    if (notes == null || SpeciesNotes.bankedBonus(notes, victim.type(), Double.MAX_VALUE) > 0D) {
      return;
    }
    fire(killer, victim, null, Mutations.farmed(killer, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    double heads = byLevel(getConfig().headMultiplierByLevel, use.level());
    boolean dropped = HunterKit.cleanKill(e, use.player())
        ? HunterKit.trophyRoll(e, use.player(), 0D, heads - 1D)
        : HunterKit.trophyRoll(e, use.player(), 1D, heads);
    if (!dropped) {
      return Outcome.MISSED;
    }
    LivingRef victim = e.entity();
    cue(victim.location().add(0D, victim.height() * 0.5D, 0D), FxCue.of(HunterPairCues.FIRST_TROPHY), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter
        .burst(Particles.TOTEM, 8, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("The first kill of each species for Field Notes is a clean Trophy Skinner kill with a better head chance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Times Trophy Skinner's head chance on a first kill at levels 1, 2 and 3.", impact = "Higher values drop more heads from new species.")
    double[] headMultiplierByLevel = {1.5D, 2D, 3D};
  }
}
