package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Crafting leading Golemancy, second ability: opening a crafting table lends the stacks of your golems' home chests
 * nearby into your free inventory slots, so crafts and Bulk Artisan batches can draw on them; the rest goes back.
 */
public final class WorkshopGolems extends PairAbility<WorkshopGolems.Config> {
  private final Loans loans = new Loans();

  public WorkshopGolems(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chest"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    loans.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryOpenEvent e) {
    PlayerRef player = e.player();
    if (e.kind() == InventoryKind.WORKBENCH && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    if (e.viewKind() == InventoryKind.WORKBENCH) {
      loans.settle(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    loans.settle(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return Outcome.MISSED;
    }
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    Loc at = player.location();
    List<InventoryRef> chests = new ArrayList<>();
    for (GolemHandle golem : registry.get().loadedOf(player.uuid())) {
      GolemAnchor chest = golem.state().homeChest();
      if (chest == null || !chest.world().equals(at.world().uid()) || chests.size() >= getConfig().mostChests) {
        continue;
      }
      BlockRef block = at.world().blockAt(chest.x(), chest.y(), chest.z());
      InventoryRef inventory = block.location().distanceSquared(at) <= radius * radius && mayOpen(player, block)
          ? block.container() : null;
      if (inventory != null && !chests.contains(inventory)) {
        chests.add(inventory);
      }
    }
    return loans.lend(player, chests, Integer.MAX_VALUE, getConfig().mostStacks) > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Access can be lost after the chest was linked, so it is checked each time the chest would lend. */
  private boolean mayOpen(PlayerRef player, BlockRef block) {
    List<BlockRef> blocks = ProtectionProbes.containerBlocks(block, true);
    for (BlockRef part : blocks) {
      if (!canAccessChest(player, part.location())) {
        return false;
      }
    }
    return ProtectionProbes.attemptContainerOpen(player, blocks);
  }

  @ConfigDescription("Crafting tables lend the stacks of your golems' home chests nearby to your inventory while they are open.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks to the farthest home chest read at levels 1, 2 and 3.", impact = "Higher values reach chests farther away.")
    double[] radiusByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Most home chests one table reads.", impact = "Higher values read more golems' chests.")
    int mostChests = 8;
    @ConfigDoc(value = "Most stacks one table lends, never more than your free slots.", impact = "Higher values lend more at once.")
    int mostStacks = 27;
  }
}
