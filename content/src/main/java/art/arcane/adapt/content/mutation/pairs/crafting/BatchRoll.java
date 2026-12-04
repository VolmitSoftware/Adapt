package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

/**
 * A roll on crafted results taken from the grid, as Masterwork rolls: once on the taken stack, and for a shift-click
 * batch again on each result the grid shows during that tick, so every stack rolls on its own.
 */
public final class BatchRoll {
  private final Map<UUID, Id> batches = new ConcurrentHashMap<>();
  private final BiFunction<PlayerRef, ItemRef, ItemRef> roll;

  public BatchRoll(BiFunction<PlayerRef, ItemRef, ItemRef> roll) {
    this.roll = roll;
  }

  /** Rolls the taken result; call from a craft handler once it knows the result qualifies. */
  public void craft(CraftItemEvent e) {
    PlayerRef player = e.player();
    batches.remove(player.uuid());
    if (!Refunds.takes(e)) {
      return;
    }
    ItemRef rolled = roll.apply(player, e.currentItem());
    if (rolled != e.currentItem()) {
      e.setCurrentItem(rolled);
    }
    Id recipe = key(e.recipeKey(), e.currentItem());
    if (Refunds.batch(e)) {
      batches.put(player.uuid(), recipe);
      AdaptApi.scheduler().runGlobal(() -> batches.remove(player.uuid(), recipe), 1);
    }
  }

  /** Rolls the next result of a running batch. */
  public void prepare(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    Id running = batches.get(e.player().uuid());
    if (running == null || result == null || result.isEmpty() || !running.equals(key(e.recipeKey(), result))) {
      return;
    }
    e.setResult(roll.apply(e.player(), result));
  }

  private static Id key(@Nullable Id recipe, ItemRef result) {
    return Objects.requireNonNullElse(recipe, result.type());
  }
}
