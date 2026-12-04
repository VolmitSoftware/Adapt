package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidalWard;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/** Seaborne leading Swords, second ability: sword kills while wet put absorption back into your Tidal Ward. */
public final class TidalEdgeWard extends PairAbility<TidalEdgeWard.Config> {
  public TidalEdgeWard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
    requires(SeaborneTidalWard.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().wardByLevel, level) / 2D, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef player = e.killer();
    if (player == null || e.directDamager() != player || !ItemKinds.isSword(player.inventory().mainHand())
        || getActiveLevel(player) <= 0 || !SeaborneKit.wet(player) || SeaborneKit.wardLevel(player) <= 0) {
      return;
    }
    fire(player, e.entity(), e.entity().location(), Mutations.farmed(player, e.entity()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (SeaborneKit.addWard(player, byLevel(getConfig().wardByLevel, use.level())) <= 0D) {
      return Outcome.MISSED;
    }
    AxeFidelity.cue(this, player, SeaborneDeclarations.Cues.SHELL_THICKEN, FxArgs.EMPTY, FxPriority.COMBAT,
        FxKind.AESTHETIC, player,
        () -> {
          Looks.shellRig(this, player.location().add(0D, 1D, 0D), 0.7D, false, 12, new Rgb(92, 190, 230), FxKind.AESTHETIC,
              player);
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("While you are wet, each sword kill puts absorption back into your Tidal Ward, even mid-fight.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Absorption points added per kill at levels 1, 2 and 3; 2 points are a heart.", impact = "Higher values refill the ward faster.")
    double[] wardByLevel = {2D, 3D, 4D};
  }
}
