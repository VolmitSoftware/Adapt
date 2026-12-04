package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsHeavyFrame;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Crafting leading Kinetics, third ability: full backpacks you carry steady you; sneaking with a mace or spear, each
 * one adds knockback resistance on top of Heavy Frame.
 */
public final class BallastPacks extends PairAbility<BallastPacks.Config> {
  private static final Id KEY = Id.adapt("ballast_packs");

  public BallastPacks(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    requires(KineticsHeavyFrame.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().perPackByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    player.removeModifier(Attributes.KNOCKBACK_RESISTANCE, KEY);
    if (e.isSneaking() && heavy(player.inventory().mainHand()) && getActiveLevel(player) > 0
        && Parents.learned(player, KineticsHeavyFrame.ID)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int full = 0;
    for (ItemRef item : player.inventory().contents()) {
      BackpackItem.Data data = item == null || !BackpackItem.isBackpack(item) ? null : BackpackItem.dataOf(item);
      if (data != null && data.getCapacity() > 0 && data.getUsed() >= data.getCapacity()) {
        full++;
      }
    }
    full = Math.min(full, getConfig().mostPacks);
    if (full <= 0) {
      return Outcome.MISSED;
    }
    player.setTransientModifier(Attributes.KNOCKBACK_RESISTANCE,
        new AttributeMod(KEY, full * byLevel(getConfig().perPackByLevel, use.level()), AttributeOperation.ADD_VALUE));
    return Outcome.INSTANT;
  }

  private static boolean heavy(ItemRef weapon) {
    String path = weapon.type().path();
    return path.equals("mace") || path.endsWith("_spear");
  }

  @ConfigDescription("Full backpacks you carry add knockback resistance while you sneak with a mace or spear.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Knockback resistance per full backpack at levels 1, 2 and 3.", impact = "Higher values steady you more.")
    double[] perPackByLevel = {0.05D, 0.08D, 0.1D};
    @ConfigDoc(value = "Most backpacks that count.", impact = "Higher values let more packs add weight.")
    int mostPacks = 3;
  }
}
