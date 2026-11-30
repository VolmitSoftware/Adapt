package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.chronos.ChronosAura;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** What the work abilities share: the task types golems finish, home chest delivery and protected breaks. */
final class GolemWork {
  /** A Breaker broke a block. */
  static final String BREAK = "break";
  /** A Lumber golem felled a log. */
  static final String FELL = "fell";
  /** A Gatherer picked a drop up. */
  static final String PICKUP = "pickup";
  /** An Angler landed a catch. */
  static final String FISH = "fish";
  private static final Id AIR = Id.minecraft("air");

  private GolemWork() {
  }

  /** The block a finished task worked on, or null when its world is gone. */
  static @Nullable BlockRef target(GolemHandle golem, GolemTask task) {
    WorldRef world = golem.entity().world();
    if (world == null || !task.target().world().equals(world.uid())) {
      return null;
    }
    return world.blockAt(task.target().blockX(), task.target().blockY(), task.target().blockZ());
  }

  /** Puts the items in the golem's home chest; whatever does not fit drops at the golem. */
  static void deliver(GolemHandle golem, List<ItemRef> items) {
    InventoryRef chest = Golems.homeChest(golem);
    Loc at = golem.entity().location();
    for (ItemRef item : items) {
      if (item == null || item.isEmpty() || item.amount() <= 0) {
        continue;
      }
      List<ItemRef> left = chest == null ? List.of(item) : chest.addItem(item);
      for (ItemRef rest : left) {
        if (rest != null && !rest.isEmpty() && at.world() != null) {
          at.world().dropItemNaturally(at.position(), rest);
        }
      }
    }
  }

  /**
   * Breaks the block for the owner when protections let them break there, returning its drops for {@code tool}; an
   * empty list when the break was refused.
   */
  static List<ItemRef> breakFor(Adaptation<?> ability, PlayerRef owner, BlockRef block, @Nullable ItemRef tool) {
    if (block.isAir() || block.isLiquid() || !ability.canBlockBreak(owner, block.location())) {
      return List.of();
    }
    List<ItemRef> drops = new ArrayList<>(block.drops(tool, null));
    block.setType(AIR, true);
    return drops;
  }

  /** Grows the crop one stage when it can grow and the owner may change it there. */
  static boolean grow(Adaptation<?> ability, PlayerRef owner, BlockRef crop) {
    if (!ChronosAura.growable(crop) || !ability.canBlockPlace(owner, crop.location())) {
      return false;
    }
    BlockStateRef state = crop.state();
    crop.setState(state.with("age", String.valueOf(state.age() + 1)), true);
    XpProvenance.recordBonemeal(crop);
    return true;
  }

  /** The first item in the golem's home chest that {@code wanted} accepts, or null. */
  static @Nullable ItemRef chestTool(GolemHandle golem, Predicate<ItemRef> wanted) {
    InventoryRef chest = Golems.homeChest(golem);
    if (chest == null) {
      return null;
    }
    for (ItemRef item : chest.contents()) {
      if (item != null && !item.isEmpty() && wanted.test(item)) {
        return item;
      }
    }
    return null;
  }
}
