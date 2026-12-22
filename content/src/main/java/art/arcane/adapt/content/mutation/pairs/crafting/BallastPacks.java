package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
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
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Crafting leading Kinetics, third ability: the backpacks you carry weigh down Heavy Frame's plant, each closing part
 * of the gap to full knockback immunity by how full it is.
 */
public final class BallastPacks extends PairAbility<BallastPacks.Config> {
  public BallastPacks(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    requires(KineticsHeavyFrame.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().perPackGapShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    check(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    check(e.player());
  }

  /** A tick later, once Heavy Frame's own handlers have planted or released the player. */
  private void check(PlayerRef player) {
    AdaptApi.scheduler().runEntity(player, () -> {
      KineticsHeavyFrame frame = PairAbility.owned(KineticsHeavyFrame.ID, KineticsHeavyFrame.class);
      if (frame != null && frame.planted(player.uuid()) && getActiveLevel(player) > 0
          && Parents.learned(player, KineticsHeavyFrame.ID)) {
        fire(player, null, player.location(), false, frame);
      }
    }, 1L);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    KineticsHeavyFrame frame = context(KineticsHeavyFrame.class);
    if (frame == null) {
      return Outcome.MISSED;
    }
    double weight = 0D;
    for (ItemRef item : player.inventory().contents()) {
      BackpackItem.Data data = item == null || !BackpackItem.isBackpack(item) ? null : BackpackItem.dataOf(item);
      if (data != null && data.getCapacity() > 0) {
        weight += Math.min(1D, Math.max(0, data.getUsed()) / (double) data.getCapacity());
      }
    }
    weight = Math.min(weight, getConfig().mostPacks);
    if (weight <= 0D) {
      return Outcome.MISSED;
    }
    double gap = Math.max(0D, 1D - frame.getKbResist(Parents.level(player, KineticsHeavyFrame.ID)));
    double value = gap * Math.min(1D, weight * byLevel(getConfig().perPackGapShareByLevel, use.level()));
    AdaptAttributeService.get().apply(player, frame.getId().toString(), KineticsHeavyFrame.SLOT_BALLAST,
        Attributes.KNOCKBACK_RESISTANCE, value, AttributeOperation.ADD_VALUE);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Backpacks you carry weigh down Heavy Frame's plant: each closes part of the gap to full knockback immunity by how full it is.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the gap to full knockback immunity each full backpack closes at levels 1, 2 and 3.", impact = "Higher values steady you more.")
    double[] perPackGapShareByLevel = {0.2D, 0.26D, 0.3D};
    @ConfigDoc(value = "Most backpacks' worth that counts.", impact = "Higher values let more packs add weight.")
    int mostPacks = 3;
  }
}
