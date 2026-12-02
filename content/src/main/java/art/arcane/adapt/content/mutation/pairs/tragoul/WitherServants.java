package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.value.Id;

/**
 * TragOul leading Nether, second ability: a servant raised with a wither skeleton skull in your off hand spends the
 * skull and wears it, and each of its hits leaves Wither.
 */
public final class WitherServants extends SkullServantAbility<WitherServants.Config> {
  public WitherServants(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coal"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(witherTicks(level) * 50D, 1), 1);
  }

  @Override
  protected Id aura() {
    return TragOulDeclarations.CUE_WITHER_SMOKE;
  }

  @Override
  protected int witherTicks(int level) {
    return byLevel(getConfig().witherTicksByLevel, level);
  }

  @ConfigDescription("A servant raised with a wither skeleton skull in your off hand wears it and its hits wither.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of Wither I each hit leaves at levels 1, 2 and 3.", impact = "Higher values make the wither last longer.")
    int[] witherTicksByLevel = {40, 60, 80};
  }
}
