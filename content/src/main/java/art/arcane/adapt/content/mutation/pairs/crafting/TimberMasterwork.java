package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Axes, second ability: logs you chop carry your mark into their planks and sticks, and tools or armor
 * crafted from that wood roll Masterwork more often.
 */
public final class TimberMasterwork extends PairAbility<TimberMasterwork.Config> {
  private static final DataKey<UUID> CHOPPED = DataKey.adapt("chopped_by", DataCodecs.UUID_STRING);
  private final BatchRoll rolls = new BatchRoll(this::reroll);

  public TimberMasterwork(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
    requires(CraftingMasterwork.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().chanceScaleByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (player == null || !isLog(e.brokenState().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    for (ItemEntityRef drop : e.items()) {
      ItemRef item = drop.item();
      if (isLog(item.type())) {
        ItemRef marked = item.copy();
        marked.data().set(CHOPPED, player.uuid());
        ItemVariants.apply(marked, ItemVariants.TIMBER_STAMP);
        drop.setItem(marked);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    if (result != null && !result.isEmpty() && isWood(result.type()) && ownWood(e.player(), e.matrix())
        && getActiveLevel(e.player()) > 0) {
      ItemRef marked = result.copy();
      marked.data().set(CHOPPED, e.player().uuid());
      ItemVariants.apply(marked, ItemVariants.TIMBER_STAMP);
      e.setResult(marked);
      return;
    }
    rolls.prepare(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    ItemRef result = e.currentItem();
    if ((CraftingMasterwork.isTool(result.type()) || Armor.is(result)) && ownWood(e.player(), e.matrix())
        && getActiveLevel(e.player()) > 0) {
      rolls.craft(e);
    }
  }

  /** A second roll that lifts the Masterwork chance to its scaled value when the first roll failed. */
  private ItemRef reroll(PlayerRef player, ItemRef gear) {
    int level = getActiveLevel(player);
    double chance = Forging.chance(player);
    if (level <= 0 || chance <= 0D || chance >= 1D || Forging.isMasterwork(gear)) {
      return gear;
    }
    double target = Math.min(1D, chance * byLevel(getConfig().chanceScaleByLevel, level));
    double second = (target - chance) / (1D - chance);
    if (ThreadLocalRandom.current().nextDouble() >= second || !fire(player, null, player.location(), false)) {
      return gear;
    }
    return Forging.force(player, gear, ThreadLocalRandom.current().nextDouble());
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.INSTANT;
  }

  private static boolean ownWood(PlayerRef player, List<ItemRef> matrix) {
    for (ItemRef cell : matrix) {
      if (cell != null && !cell.isEmpty() && player.uuid().equals(cell.data().get(CHOPPED))) {
        return true;
      }
    }
    return false;
  }

  private static boolean isLog(Id type) {
    String path = type.path();
    return path.endsWith("_log") || path.endsWith("_stem") || path.endsWith("_wood") || path.endsWith("_hyphae");
  }

  private static boolean isWood(Id type) {
    return type.path().endsWith("_planks") || "stick".equals(type.path());
  }

  @ConfigDescription("Logs you chop mark the planks and sticks cut from them, and gear crafted from your own wood rolls Masterwork more often.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Masterwork chance times this for gear of your own wood, at levels 1, 2 and 3.", impact = "Higher values make home grown gear roll Masterwork more often.")
    double[] chanceScaleByLevel = {1.25D, 1.5D, 2D};
  }
}
