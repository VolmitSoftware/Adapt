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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Pickaxes leading Discovery, second ability: heads and skulls Trophy Polish breaks free come out appraised and pay
 * an appraisal's worth of experience at once. Abilities never pay skill XP, so the appraisal pays experience orbs.
 */
public final class PolishedRelic extends PairAbility<PolishedRelic.Config> {
  private static final Id RELIC_APPRAISER = Id.adapt("discovery/relic_appraiser");

  public PolishedRelic(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_skeleton_skull"));
    requires(PickaxeSignals.TROPHY_POLISH, RELIC_APPRAISER);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().multiplierByLevel, level), 1) + "x", 1);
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
    if (getActiveLevel(player) <= 0 || !PickaxeSignals.polished(e)
        || PickaxeSignals.active(RELIC_APPRAISER, player) == null) {
      return;
    }
    fire(player, null, e.block().center(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.at();
    if (at == null) {
      return Outcome.MISSED;
    }
    int experience = (int) Math.round(getConfig().appraisalExperience * byLevel(getConfig().multiplierByLevel, use.level()));
    if (experience <= 0) {
      return Outcome.MISSED;
    }
    if (PickaxeSignals.flyExperience(use.player(), at, experience)) {
      return Outcome.INSTANT;
    }
    at.world().spawnExperience(at.position(), experience);
    cue(at, new FxCue(PickaxesDeclarations.CUE_RELIC_APPRAISE, FxArgs.builder()
            .vector("direction", use.player().location().direction()).build()), FxPriority.TRAIL, FxKind.AESTHETIC,
        use.player(), (FxEmitter fallback) -> fallback.particle(Particles.END_ROD, 6, 0, 0.3D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Heads and skulls Trophy Polish breaks free come out appraised and pay experience at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience one appraisal is worth before the level multiplier.", impact = "Higher values pay more per head.")
    int appraisalExperience = 8;
    @ConfigDoc(value = "Times an appraisal's experience paid at levels 1, 2 and 3.", impact = "Higher values pay more.")
    double[] multiplierByLevel = {1.5D, 2D, 2.5D};
  }
}
