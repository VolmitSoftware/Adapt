package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationPlane;
import art.arcane.adapt.content.adaptation.excavation.ExcavationTunneler;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Crafting leading Excavation, third ability: a Masterwork shovel makes Tunneler take extra cells around each block,
 * from the ring one block further out once Tunneler has taken the whole ring.
 */
public final class MasterworkSpade extends PairAbility<MasterworkSpade.Config> {
  private final ExcavationPlane plane = new ExcavationPlane(this, 2, (PlayerRef player, List<BlockRef> carved) -> {
  });

  public MasterworkSpade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
    requires(ExcavationTunneler.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().cellsByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    ItemRef shovel = player.inventory().mainHand();
    if (!shovel.type().path().endsWith("_shovel") || !Forging.isMasterwork(shovel) || getActiveLevel(player) <= 0) {
      return;
    }
    if (!Parents.learned(player, ExcavationTunneler.ID)) {
      return;
    }
    fire(player, null, e.block().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockBreakEvent e = context(BlockBreakEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    boolean carved = plane.carve(use.player(), e.block(), byLevel(getConfig().cellsByLevel, use.level()),
        getConfig().durabilityPerCell, (Id type) -> true);
    return carved ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A Masterwork shovel makes Tunneler take extra cells around each block you dig.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra cells taken around each block at levels 1, 2 and 3.", impact = "Higher values dig wider.")
    int[] cellsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Shovel durability each extra cell costs, as Tunneler charges.", impact = "Higher values wear the shovel faster.")
    int durabilityPerCell = 1;
  }
}
