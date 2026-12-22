package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Nether leading Herbalism, first ability: Nether plants you eat with Crimson Feast count as food for Herbalist's
 * Hippo, and each gives a short Fire Resistance in any world.
 */
public final class FungalDiet extends FeastAbility<FungalDiet.Config> {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");

  public FungalDiet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("warped_fungus"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().fireResistTicksByLevel, level) * 50L, 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    if (eaten() == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    HerbalismHungryHippo.feed(player, LeechFeast.hippoBonus(player));
    player.addEffect(EffectInstance.of(FIRE_RESISTANCE, byLevel(getConfig().fireResistTicksByLevel, use.level()), 0)
        .withParticles(false));
    cue(player, new FxCue(NetherDeclarations.Cues.FUNGAL_FEAST, FxArgs.EMPTY), FxPriority.AMBIENT, FxKind.AESTHETIC,
        player,
        (FxEmitter fallback) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Nether plants you eat get Herbalist's Hippo's bonus and a short Fire Resistance anywhere.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fire Resistance each plant gives, in ticks, at levels 1, 2 and 3.", impact = "Higher values protect you longer.")
    int[] fireResistTicksByLevel = {400, 800, 1200};
  }
}
