package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Enchanting leading Chronos, third ability: each enchant you commit pours time into the Time in a Bottle you carry. */
public final class SpentHours extends PairAbility<SpentHours.Config> {
  public SpentHours(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().secondsByLevel, level) * 1000D, 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || e.enchantsToAdd().isEmpty() || bottleSlot(player) < 0) {
      return;
    }
    fire(player, null, e.table().location().add(0.5D, 1D, 0.5D), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int slot = bottleSlot(player);
    if (slot < 0 || context(EnchantItemEvent.class) == null) {
      return Outcome.MISSED;
    }
    PlayerInventoryRef inventory = player.inventory();
    ItemRef bottle = inventory.item(slot);
    double stored = ChronoTimeBottle.getStoredSeconds(bottle);
    double filled = Math.min(getConfig().maximumSeconds, stored + byLevel(getConfig().secondsByLevel, use.level()));
    if (filled <= stored) {
      return Outcome.MISSED;
    }
    ItemRef poured = bottle.copy();
    ChronoTimeBottle.setStoredSeconds(poured, filled);
    inventory.setItem(slot, poured);
    EnchantItemEvent e = context(EnchantItemEvent.class);
    EnchantingCues.feed(this, player.eyeLocation(), e.table().location().add(0.5D, 1D, 0.5D),
        player.location().add(0, 1D, 0), AdaptParticles.GLYPH.type(), AdaptParticles.SAND_GRAIN.type(), null,
        FxPriority.AMBIENT, player, (FxEmitter fx) -> fx.particle(Particles.REVERSE_PORTAL, 6, 0, 0, 0, 0.3D, 0.03D));
    return Outcome.INSTANT;
  }

  private static int bottleSlot(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (item != null && !item.isEmpty() && ChronoTimeBottle.isBindableItem(item)) {
        return slot;
      }
    }
    return -1;
  }

  @ConfigDescription("Each enchant you commit pours time into the Time in a Bottle you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds poured in per enchant at levels 1, 2 and 3.", impact = "Higher values fill bottles faster.")
    double[] secondsByLevel = {10D, 20D, 30D};
    @ConfigDoc(value = "Most seconds a bottle can hold through this ability.", impact = "Higher values allow fuller bottles.")
    double maximumSeconds = 3_600D;
  }
}
