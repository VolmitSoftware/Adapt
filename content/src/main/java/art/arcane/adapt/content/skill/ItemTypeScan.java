package art.arcane.adapt.content.skill;

import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.value.Id;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/** Walks an inventory a slice at a time and reports each item type the first time this walk meets it. */
final class ItemTypeScan {
  private final InventoryRef inventory;
  private final Set<Id> met = new HashSet<>();
  private int cursor;

  ItemTypeScan(InventoryRef inventory, int cursor) {
    this.inventory = inventory;
    this.cursor = Math.max(0, cursor);
  }

  /** Reads up to {@code budget} slots from the cursor, passing each type not met before to {@code fresh}. Returns the slots read. */
  int advance(int budget, Consumer<Id> fresh) {
    int size = inventory.size();
    if (budget <= 0 || cursor >= size) {
      cursor = Math.max(cursor, size);
      return 0;
    }
    int from = cursor;
    int to = (int) Math.min((long) from + budget, size);
    cursor = inventory.forEachType(from, to, (Id type) -> {
      if (met.add(type)) {
        fresh.accept(type);
      }
    });
    return cursor - from;
  }

  boolean done() {
    return cursor >= inventory.size();
  }

  int cursor() {
    return cursor;
  }
}
