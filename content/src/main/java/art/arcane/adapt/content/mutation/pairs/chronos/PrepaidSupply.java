package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Items taken from the owner's supplies before the rebuild starts, handed to the batch one per block. */
final class PrepaidSupply implements BuildPayment {
  private final BuildPayment source;
  private final List<ItemRef> held = new ArrayList<>();

  PrepaidSupply(BuildPayment source) {
    this.source = source;
  }

  boolean prepay(ItemRef unit) {
    ItemRef taken = source.take(unit);
    if (taken == null) {
      return false;
    }
    synchronized (held) {
      held.add(taken);
    }
    return true;
  }

  @Override
  public @Nullable ItemRef take(ItemRef unit) {
    synchronized (held) {
      for (int i = 0; i < held.size(); i++) {
        if (held.get(i).isSimilar(unit)) {
          return held.remove(i);
        }
      }
    }
    return null;
  }

  @Override
  public void giveBack(ItemRef taken) {
    synchronized (held) {
      held.add(taken);
    }
  }

  /** Returns every item the rebuild did not use to where it came from. */
  void refund() {
    List<ItemRef> left;
    synchronized (held) {
      left = List.copyOf(held);
      held.clear();
    }
    for (ItemRef item : left) {
      source.giveBack(item);
    }
  }
}
