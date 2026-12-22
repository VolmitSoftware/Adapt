package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/** Hunter leading Trag'Oul, third ability: clean trophy kills can also drop a Bone Harvest globe. */
public final class TrophyBones extends PairAbility<TrophyBones.Config> {
  public TrophyBones(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
    requires(TragoulBoneHarvest.ID, StalkersTrail.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer != null && getActiveLevel(killer) > 0 && HunterKit.level(killer, TragoulBoneHarvest.ID) > 0
        && HunterKit.cleanKill(e, killer)) {
      fire(killer, null, e.entity().location(), Mutations.farmed(killer, e.entity()), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    TragoulBoneHarvest harvest = PairAbility.owned(TragoulBoneHarvest.ID, TragoulBoneHarvest.class);
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (e == null || harvest == null || random.nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    harvest.dropGlobe(use.player(), e.entity().location(), random.nextBoolean(), harvest.getActiveLevel(use.player()));
    cue(e.entity().location().add(0D, e.entity().height() * 0.5D, 0D), FxCue.of(HunterPairCues.TROPHY_BONES), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Clean trophy kills can also drop a Bone Harvest globe.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of the globe at levels 1, 2 and 3.", impact = "Higher values drop more globes.")
    double[] chanceByLevel = {0.45D, 0.65D, 0.9D};
  }
}
