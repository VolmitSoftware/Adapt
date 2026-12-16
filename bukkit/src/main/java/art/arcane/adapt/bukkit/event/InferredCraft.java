package art.arcane.adapt.bukkit.event;

import org.bukkit.Material;
import org.bukkit.entity.HumanEntity;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.inventory.ItemStack;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

/**
 * Spigot has no post-craft event. Check for consumption before the next click or close can change the
 * grid, or on the following tick if the player leaves it alone. A full inventory can make a click a no-op.
 */
final class InferredCraft implements BooleanSupplier {
  private static final Map<HumanEntity, WeakReference<InferredCraft>> PENDING = Collections.synchronizedMap(new WeakHashMap<>());
  private final CraftItemEvent click;
  private final ItemStack[] before;
  private Boolean consumed;

  private InferredCraft(CraftItemEvent click) {
    this.click = click;
    this.before = click.getInventory().getMatrix().clone();
    for (int i = 0; i < before.length; i++) {
      if (before[i] != null) {
        before[i] = before[i].clone();
      }
    }
  }

  static InferredCraft track(CraftItemEvent click) {
    InferredCraft prior = finishBefore(click.getWhoClicked(), click);
    if (prior != null) {
      return prior;
    }
    InferredCraft check = new InferredCraft(click);
    PENDING.put(click.getWhoClicked(), new WeakReference<>(check));
    return check;
  }

  static InferredCraft finishBefore(HumanEntity player, Object next) {
    WeakReference<InferredCraft> ref = PENDING.get(player);
    InferredCraft prior = ref == null ? null : ref.get();
    if (prior != null) {
      if (prior.click == next) {
        return prior;
      }
      prior.getAsBoolean();
    }
    return null;
  }

  @Override
  public boolean getAsBoolean() {
    if (consumed == null) {
      consumed = !click.isCancelled() && gridSpent(before, click.getInventory().getMatrix());
      WeakReference<InferredCraft> ref = PENDING.get(click.getWhoClicked());
      if (ref != null && ref.get() == this) {
        PENDING.remove(click.getWhoClicked(), ref);
      }
    }
    return consumed;
  }

  static boolean gridSpent(ItemStack[] before, ItemStack[] after) {
    if (before.length != after.length) {
      return false;
    }
    boolean spent = false;
    for (int i = 0; i < before.length; i++) {
      ItemStack ingredient = before[i];
      if (ingredient == null || ingredient.getType() == Material.AIR || ingredient.getAmount() <= 0) {
        continue;
      }
      if (after[i] != null && ingredient.isSimilar(after[i]) && after[i].getAmount() >= ingredient.getAmount()) {
        return false;
      }
      spent = true;
    }
    return spent;
  }
}
