package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Excavation leading Golemancy, first ability: near one of your Gatherer golems, what you dig with a shovel goes to
 * it instead of you and ends up in its home chest. The spoil is put straight into that chest rather than walked
 * there, so it never sits in the golem's own cargo.
 */
public final class SpoilCart extends PairAbility<SpoilCart.Config> {
  public SpoilCart(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chest_minecart"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || e.items().isEmpty() || !ItemKinds.isShovel(player.inventory().mainHand())) {
      return;
    }
    GolemHandle gatherer = Golems.nearest(player, GolemCoreType.GATHERER, byLevel(getConfig().radiusByLevel, level));
    if (gatherer != null) {
      fire(player, gatherer.entity(), gatherer.entity().location(), false, new Haul(e, gatherer));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Haul haul = context(Haul.class);
    if (haul == null) {
      return Outcome.MISSED;
    }
    GolemAnchor anchor = haul.gatherer().state().homeChest();
    WorldRef world = use.player().world();
    if (anchor == null || !anchor.world().equals(world.uid()) || !world.isChunkLoaded(anchor.x() >> 4, anchor.z() >> 4)) {
      return Outcome.MISSED;
    }
    InventoryRef chest = world.blockAt(anchor.x(), anchor.y(), anchor.z()).container();
    if (chest == null) {
      return Outcome.MISSED;
    }
    boolean moved = false;
    Loc lid = new Loc(world, anchor.x() + 0.5D, anchor.y() + 1D, anchor.z() + 0.5D);
    for (ItemEntityRef drop : new ArrayList<>(haul.event().items())) {
      ExcavationFidelity.flyTo(drop.item(), drop.location(), lid, null);
      List<ItemRef> left = chest.addItem(drop.item().copy());
      if (left.isEmpty()) {
        haul.event().items().remove(drop);
        drop.remove();
        moved = true;
      } else if (left.get(0).amount() < drop.item().amount()) {
        drop.setItem(left.get(0));
        moved = true;
      }
    }
    return moved ? Outcome.INSTANT : Outcome.MISSED;
  }

  private record Haul(BlockDropItemEvent event, GolemHandle gatherer) {
  }

  @ConfigDescription("Near your Gatherer golem, shovel drops go into its home chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from the Gatherer golem the dig may be at levels 1, 2 and 3.", impact = "Higher values haul from farther away.")
    double[] radiusByLevel = {8D, 12D, 16D};
  }
}
