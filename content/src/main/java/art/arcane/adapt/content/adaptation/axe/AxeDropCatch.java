package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Moves a broken block's drops into the breaking player's inventory, for Drop to Inventory and Timberfall. */
public final class AxeDropCatch {
  private AxeDropCatch() {
  }

  /** How many stacks were caught and whether any of them overflowed the inventory onto the ground. */
  public record Caught(int count, boolean overflow, boolean flown) {
  }

  /** Moves every drop {@code accepts} allows into the player's inventory. */
  public static Caught transfer(BlockDropItemEvent e, PlayerRef p, Predicate<Id> accepts) {
    List<ItemEntityRef> items = new ArrayList<>(e.items());
    int caught = 0;
    boolean overflow = false;
    boolean flown = false;
    Loc from = e.block().location().add(0.5D, 0.5D, 0.5D);
    for (ItemEntityRef i : items) {
      if (!accepts.test(i.item().type())) {
        continue;
      }
      ItemRef stack = i.item().copy();
      int remaining = p.inventory().remainingAfterAdd(stack);
      if (!ProtectionProbes.attemptBlockDropPickup(p, i, remaining, e.block().location()) || i.isDead()) {
        continue;
      }
      stack = i.item().copy();
      if (!e.items().remove(i)) {
        continue;
      }
      caught++;
      if (AxeFidelity.flyIn(stack, from, p)) {
        flown = true;
        overflow |= remaining > 0;
        ItemRef arriving = stack;
        if (!AdaptApi.scheduler().runEntity(p, () -> give(p, arriving),
            AxeFidelity.FLY_IN_TICKS, () -> from.world().dropItem(from.position(), arriving))) {
          give(p, arriving);
        }
        continue;
      }
      List<ItemRef> leftovers = p.inventory().addItem(stack);
      if (leftovers != null && !leftovers.isEmpty()) {
        for (ItemRef leftover : leftovers) {
          p.world().dropItem(p.location().position(), leftover);
        }
        overflow = true;
      }
    }
    return new Caught(caught, overflow, flown);
  }

  private static void give(PlayerRef p, ItemRef stack) {
    for (ItemRef leftover : p.inventory().addItem(stack)) {
      p.world().dropItem(p.location().position(), leftover);
    }
  }
}
