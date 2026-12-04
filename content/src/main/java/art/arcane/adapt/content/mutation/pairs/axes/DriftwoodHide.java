package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidalWard;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.UUID;

/** Axes leading Seaborne, third ability: logs chopped while wet feed Tidal Ward, even during its pause after a hit. */
public final class DriftwoodHide extends PairAbility<DriftwoodHide.Config> {
  public DriftwoodHide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mangrove_log"));
    requires(SeaborneTidalWard.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().wardPerLogByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || !ItemKinds.isAxe(player.inventory().mainHand()) || !ItemKinds.isLog(e.block().type())
        || getActiveLevel(player) <= 0 || !SeaborneWet.isWet(player)) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    SeaborneTidalWard tidal = owned(SeaborneTidalWard.ID, SeaborneTidalWard.class);
    int tidalLevel = AxesKit.level(player, tidal);
    if (tidalLevel <= 0) {
      return Outcome.MISSED;
    }
    SeaborneTidalWard.Ward ward = tidal.wards.computeIfAbsent(player.uuid(), (UUID ignored) -> new SeaborneTidalWard.Ward());
    double before = Math.min(ward.points, Math.max(0D, player.absorption()));
    double next = Math.min(tidal.getCap(tidalLevel), before + byLevel(getConfig().wardPerLogByLevel, use.level()));
    if (next <= before) {
      return Outcome.MISSED;
    }
    ward.points = next;
    tidal.apply(player, ward, before);
    AxesKit.cue(this, player, AxesDeclarations.CUE_DRIFTWOOD, FxArgs.EMPTY, FxPriority.GAMEPLAY, player, () -> {
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Logs you chop in the rain or standing in water add to your Tidal Ward.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ward points added per log at levels 1, 2 and 3.", impact = "Higher values fill the ward faster.")
    double[] wardPerLogByLevel = {1D, 1.5D, 2D};
  }
}
