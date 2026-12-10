package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Architect, third ability: Chalk Line wands you craft roll Masterwork, and a Masterwork wand sets
 * points from farther away.
 */
public final class FineChalk extends PairAbility<FineChalk.Config> {
  private static final Id REACH = Id.adapt("fine_chalk_reach");
  private final BatchRoll rolls = new BatchRoll((PlayerRef player, ItemRef wand) ->
      getActiveLevel(player) > 0 ? Forging.roll(player, wand, 1D, ThreadLocalRandom.current()::nextDouble) : wand);

  public FineChalk(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stick"));
    needs(PlatformNeed.attribute(Attributes.BLOCK_INTERACTION_RANGE));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    if (ChalkWandItem.read(e.currentItem()) != null && getActiveLevel(e.player()) > 0) {
      rolls.craft(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrepareItemCraftEvent e) {
    rolls.prepare(e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void on(PlayerInteractEvent e) {
    reach(e.player(), e.player().inventory().mainHand());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    reach(e.player(), e.player().inventory().item(e.newSlot()));
  }

  /** Lengthens the player's reach while a Masterwork wand is in hand, and puts it back when it is not. */
  private void reach(PlayerRef player, ItemRef held) {
    if (ChalkWandItem.read(held) == null || !Forging.isMasterwork(held) || getActiveLevel(player) <= 0) {
      player.removeModifier(Attributes.BLOCK_INTERACTION_RANGE, REACH);
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    use.player().setTransientModifier(Attributes.BLOCK_INTERACTION_RANGE,
        new AttributeMod(REACH, byLevel(getConfig().reachByLevel, use.level()), AttributeOperation.ADD_VALUE));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Chalk Line wands you craft roll Masterwork, and a Masterwork wand sets points farther away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks past arm's reach a Masterwork wand sets points at levels 1, 2 and 3.", impact = "Higher values let you mark guides from farther away.")
    double[] reachByLevel = {8D, 12D, 16D};
  }
}
