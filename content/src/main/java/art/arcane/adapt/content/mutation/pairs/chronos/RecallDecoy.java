package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Chronos leading Stealth, first ability: a recall leaves a Shadow Decoy where you stood. The decoy keeps you invisible
 * while it lasts, as every Shadow Decoy does, so you reach your mark unseen. The rewind has already moved you when it
 * is seen, so the decoy is set back to where the rewind began.
 */
public final class RecallDecoy extends RecallKit<RecallDecoy.Config> {
  /** Ticks the rewind's last afterimage holds at the departure before it becomes the decoy. */
  private static final int SOLIDIFY_TICKS = 5;

  public RecallDecoy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().decoyTicksByLevel, level) * 50D, 0), 1);
  }

  @Override
  protected void cast(PlayerRef player, Recall recall) {
    fire(player, null, recall.departure(), false, recall);
  }

  @Override
  public Outcome run(BlockUse use) {
    StealthShadowDecoy decoys = owned(StealthShadowDecoy.ID, StealthShadowDecoy.class);
    Recall recall = context(Recall.class);
    if (recall == null || decoys == null || !decoys.isEnabled()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int ticks = byLevel(getConfig().decoyTicksByLevel, use.level());
    if (DecoyPort.current().available()) {
      ChronosFidelity.accent(this, recall.departure(), ChronosCues.REWIND_MARK, FxArgs.EMPTY, player);
      Loc departure = recall.departure();
      return AdaptApi.scheduler().runAt(departure, () -> {
        if (player.isOnline() && decoys.isEnabled()) {
          decoys.spawnDecoy(this, player, departure, ticks, getConfig().aggroRadius, (PlayerRef owner) -> {
          });
        }
      }, SOLIDIFY_TICKS) ? Outcome.INSTANT : Outcome.MISSED;
    }
    EntityRef anchor = decoys.spawnDecoy(this, player, ticks, getConfig().aggroRadius, (PlayerRef owner) -> {
    });
    if (anchor == null) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(anchor, () -> anchor.teleport(recall.departure(), TeleportCause.PLUGIN));
    ChronosFidelity.accent(this, recall.departure(), ChronosCues.REWIND_MARK, FxArgs.EMPTY, player);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Second Chance rewind leaves a Shadow Decoy where you stood while you return to your mark unseen.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the decoy lasts and keeps you invisible, in ticks, at levels 1, 2 and 3.", impact = "Higher values keep hunters on the decoy longer.")
    int[] decoyTicksByLevel = {100, 140, 180};
    @ConfigDoc(value = "How far the decoy pulls hostile mobs onto itself, in blocks.", impact = "Higher values distract mobs from farther away.")
    double aggroRadius = 12D;
  }
}
