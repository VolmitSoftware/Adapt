package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Pickaxes leading Trag'oul, third ability: a head or skull Trophy Polish breaks free also drops a Bone Harvest bone
 * globe, picked up as Bone Harvest's own.
 */
public final class GraveRobber extends PairAbility<GraveRobber.Config> {
  public GraveRobber(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
    requires(PickaxeSignals.TROPHY_POLISH, TragoulBoneHarvest.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !PickaxeSignals.polished(e)) {
      return;
    }
    fire(player, null, e.block().center(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.at();
    PlayerRef player = use.player();
    TragoulBoneHarvest harvest = PairAbility.owned(TragoulBoneHarvest.ID, TragoulBoneHarvest.class);
    int harvestLevel = PickaxeSignals.level(TragoulBoneHarvest.ID, player);
    if (at == null || harvest == null || harvestLevel <= 0
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    harvest.dropGlobe(player, at, false, harvestLevel);
    cue(at, new FxCue(PickaxesDeclarations.CUE_GLOBE_POP, FxArgs.EMPTY), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.SOUL, 4, 0, 0.2D, 0, 0.2D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Heads and skulls Trophy Polish breaks free also drop a Bone Harvest globe.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of a globe per polished head at levels 1, 2 and 3.", impact = "Higher values drop more globes.")
    double[] chanceByLevel = {1D / 3D, 0.5D, 1D};
  }
}
