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
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * TragOul leading Crafting, third ability: a servant raised with a mob head in your pack wears a copy of it and hits
 * harder, without spending the head; at level 3 a wither skeleton skull also makes its hits wither.
 */
public final class SkullRaised extends SkullServantAbility<SkullRaised.Config> {
  private static final Id WITHER_SKULL = Id.minecraft("wither_skeleton_skull");
  private static final Set<Id> HEADS = Set.of(Id.minecraft("skeleton_skull"), WITHER_SKULL, Id.minecraft("zombie_head"),
      Id.minecraft("creeper_head"), Id.minecraft("piglin_head"), Id.minecraft("dragon_head"));
  private static final Id MODIFIER = Id.adapt("tragoul-skull-raised");

  public SkullRaised(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_skeleton_skull"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, onOff(witherTicks(level, WITHER_SKULL) > 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  protected void crown(MobRef servant, int level) {
    servant.setModifier(Attributes.ATTACK_DAMAGE,
        new AttributeMod(MODIFIER, byLevel(getConfig().damageByLevel, level), AttributeOperation.ADD_VALUE));
  }

  @Override
  protected boolean ready(PlayerRef player) {
    return crown(player) != null;
  }

  @Override
  protected @Nullable Id crown(PlayerRef player) {
    ItemRef off = player.inventory().offHand();
    if (!off.isEmpty() && HEADS.contains(off.type())) {
      return off.type();
    }
    for (int slot = 0; slot < Math.min(36, player.inventory().size()); slot++) {
      ItemRef item = player.inventory().item(slot);
      if (!item.isEmpty() && HEADS.contains(item.type())) {
        return item.type();
      }
    }
    return null;
  }

  @Override
  protected Id aura() {
    return TragOulDeclarations.CUE_SKULL_EMBER;
  }

  @Override
  protected int witherTicks(int level, Id head) {
    return level >= getConfig().witherLevel && WITHER_SKULL.equals(head) ? getConfig().witherTicks : 0;
  }

  @ConfigDescription("Raised servants wear a copy of your first carried mob head and hit harder. Your off hand picks the head. At rank three a wither skeleton skull also inflicts Wither.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Attack damage the skull adds at levels 1, 2 and 3.", impact = "Higher values make skull servants hit harder.")
    double[] damageByLevel = {2D, 4D, 6D};
    @ConfigDoc(value = "Lowest level at which the servant's hits wither.", impact = "Lower values bring the wither sooner.")
    int witherLevel = 3;
    @ConfigDoc(value = "Ticks of Wither each hit of a wither skull servant leaves once it withers.", impact = "Higher values make the wither last longer.")
    int witherTicks = 60;

    public Config() {
      cooldownMillisByLevel = new long[]{24_000L, 16_000L, 8_000L};
    }
  }
}
