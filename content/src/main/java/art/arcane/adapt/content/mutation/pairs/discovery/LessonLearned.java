package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Discovery leading Blocking, third ability: Experimental Resistance takes its price from the shield in your hand
 * instead of your levels.
 */
public final class LessonLearned extends ResistPayingAbility<LessonLearned.Config> {
  private static final int CRACK_TICKS = 30;

  public LessonLearned(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, durability(level), 1);
  }

  @Override
  protected boolean covers(PlayerRef player, int level, int levels) {
    return shieldHand(player, durability(level)) != null;
  }

  @Override
  protected boolean pay(PlayerRef player, int level, int levels) {
    int durability = durability(level);
    Hand hand = shieldHand(player, durability);
    if (hand == null) {
      return false;
    }
    PlayerInventoryRef inventory = player.inventory();
    ItemRef shield = inventory.hand(hand);
    shield.setDamage(shield.damage() + durability);
    boolean bare = ItemVariants.bareShield(shield);
    inventory.setHand(hand, shield);
    int worn = shield.maxDamage() <= 0 ? 0 : Math.min(100, shield.damage() * 100 / shield.maxDamage());
    if (ItemVariants.live() && bare) {
      int crack = Math.min(ItemVariants.SHIELD_CRACK.size() - 1, worn * ItemVariants.SHIELD_CRACK.size() / 100);
      ItemVariants.flashShield(player, ItemVariants.SHIELD_CRACK.get(crack), CRACK_TICKS);
      fx(player.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player)
          .sound(Sounds.ITEM_SHIELD_BREAK, 0.35F, 1.6F);
    } else {
      fx(player.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .burst(Particles.CRIT, 10, 0.5D);
    }
    return true;
  }

  /** The hand holding a shield with more than {@code durability} uses left, main hand first; null when none does. */
  static @Nullable Hand shieldHand(PlayerRef player, int durability) {
    for (Hand hand : new Hand[]{Hand.MAIN_HAND, Hand.OFF_HAND}) {
      ItemRef item = player.inventory().hand(hand);
      if (item != null && BlockingShields.isShield(item) && !item.isUnbreakable()
          && item.maxDamage() - item.damage() > durability) {
        return hand;
      }
    }
    return null;
  }

  int durability(int level) {
    return Math.max(1, byLevel(getConfig().durabilityByLevel, level));
  }

  @ConfigDescription("Experimental Resistance takes its price from the shield in your hand instead of your levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shield durability one save costs at levels 1, 2 and 3.", impact = "Lower values wear the shield less per save.")
    int[] durabilityByLevel = {50, 40, 30};
  }
}
