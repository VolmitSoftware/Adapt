package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Id;

/**
 * TragOul leading Crafting, third ability: a servant raised with a wither skeleton skull in your off hand spends the
 * skull, wears it and hits harder; at level 3 its hits wither.
 */
public final class SkullRaised extends SkullServantAbility<SkullRaised.Config> {
  private static final Id MODIFIER = Id.adapt("tragoul-skull-raised");

  public SkullRaised(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_skeleton_skull"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, onOff(witherTicks(level) > 0), 2);
  }

  @Override
  protected void crown(MobRef servant, int level) {
    servant.setModifier(Attributes.ATTACK_DAMAGE,
        new AttributeMod(MODIFIER, byLevel(getConfig().damageByLevel, level), AttributeOperation.ADD_VALUE));
  }

  @Override
  protected Id aura() {
    return TragOulDeclarations.CUE_SKULL_EMBER;
  }

  @Override
  protected int witherTicks(int level) {
    return level >= getConfig().witherLevel ? getConfig().witherTicks : 0;
  }

  @ConfigDescription("A servant raised with a wither skeleton skull in your off hand wears it and hits harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Attack damage the skull adds at levels 1, 2 and 3.", impact = "Higher values make skull servants hit harder.")
    double[] damageByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Lowest level at which the servant's hits wither.", impact = "Lower values bring the wither sooner.")
    int witherLevel = 3;
    @ConfigDoc(value = "Ticks of Wither each hit leaves once it withers.", impact = "Higher values make the wither last longer.")
    int witherTicks = 60;
  }
}
