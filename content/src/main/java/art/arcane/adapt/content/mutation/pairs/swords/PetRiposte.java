package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.UUID;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;

/** Swords leading Taming, third ability: a pet near you taking a hit arms your Riposte Window. */
public final class PetRiposte extends PairAbility<PetRiposte.Config> {
  public PetRiposte(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
    requires(SwordsRiposteWindow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef pet) || pet instanceof PlayerRef) {
      return;
    }
    UUID ownerId = pet.tameOwner();
    LivingRef attacker = Ripostes.attacker(e);
    if (ownerId == null || attacker == null || ownerId.equals(attacker.uuid())
        || !(AdaptApi.platform().host().player(ownerId) instanceof PlayerRef owner) || getActiveLevel(owner) <= 0
        || SwordsKit.riposteWindow() == null || SwordsKit.riposteArmed(owner)
        || !owner.location().sameWorld(pet.location())
        || owner.location().distance(pet.location()) > byLevel(getConfig().radiusByLevel, getActiveLevel(owner))) {
      return;
    }
    fire(owner, attacker, pet.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!SwordsKit.armRiposte(player, byLevel(getConfig().windowMillisByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0, 1, 0), new FxCue(SwordsPairCues.PET_RIPOSTE, FxArgs.builder()
        .vector("pet", use.center().add(0, 0.6D, 0).position()).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, player, (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 8, 0.3D, 0.4D, 0.3D, 0.1D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A pet near you taking a hit arms your Riposte Window.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you a struck pet may be at levels 1, 2 and 3.", impact = "Higher values let farther pets arm it.")
    double[] radiusByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "How long the riposte stays armed at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time for the answering hit.")
    long[] windowMillisByLevel = {2_000L, 3_000L, 4_000L};
  }
}
