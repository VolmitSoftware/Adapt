package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

/**
 * The drops of Excavation's break batches: Tunneler and Landshaper planes and the Landshaper and Burrow shafts. Each
 * break's item entities go to every {@link #onDrops} listener once. A listener takes a drop by removing it from the
 * list; it is then gone from the world.
 */
public final class ExcavationBatches {
  private static final Map<Id, BiConsumer<PlayerRef, List<ItemEntityRef>>> LISTENERS = new ConcurrentHashMap<>();
  private static final ThreadLocal<UUID> BREAKING = new ThreadLocal<>();

  private ExcavationBatches() {
  }

  /** Subscribes the drop listener that reports plane breaks. */
  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Drops());
  }

  /** Hears the drops of every batch break under {@code key}; a second listener under the same key replaces it. */
  public static void onDrops(Id key, BiConsumer<PlayerRef, List<ItemEntityRef>> listener) {
    LISTENERS.put(key, listener);
  }

  /** Stops the listener under {@code key}. */
  public static void stop(Id key) {
    LISTENERS.remove(key);
  }

  /** Runs one batch break for {@code player}; the drop events it raises for them go to the listeners. */
  public static boolean breaking(PlayerRef player, BooleanSupplier breaks) {
    UUID previous = BREAKING.get();
    BREAKING.set(player.uuid());
    try {
      return breaks.getAsBoolean();
    } finally {
      if (previous == null) {
        BREAKING.remove();
      } else {
        BREAKING.set(previous);
      }
    }
  }

  /**
   * Breaks {@code block} with {@code tool}'s drops scattered at the block, as {@link BlockRef#breakNaturally} does,
   * and reports the dropped entities. False when the block is air.
   */
  public static boolean breakNaturally(PlayerRef player, BlockRef block, ItemRef tool) {
    if (block.isAir()) {
      return false;
    }
    List<ItemRef> items = block.drops(tool, player);
    block.setType(Id.minecraft("air"), true);
    Vec3 center = block.center().position();
    List<ItemEntityRef> dropped = new ArrayList<>(items.size());
    for (ItemRef item : items) {
      ItemEntityRef entity = block.world().dropItemNaturally(center, item);
      if (entity != null) {
        dropped.add(entity);
      }
    }
    publish(player, dropped);
    return true;
  }

  static void publish(PlayerRef player, List<ItemEntityRef> items) {
    if (LISTENERS.isEmpty() || items.isEmpty()) {
      return;
    }
    List<ItemEntityRef> offered = List.copyOf(items);
    for (BiConsumer<PlayerRef, List<ItemEntityRef>> listener : LISTENERS.values()) {
      if (items.isEmpty()) {
        break;
      }
      listener.accept(player, items);
    }
    for (ItemEntityRef entity : offered) {
      if (!items.contains(entity)) {
        entity.remove();
      }
    }
  }

  static boolean breakingFor(PlayerRef player) {
    UUID breaking = BREAKING.get();
    return breaking != null && player != null && breaking.equals(player.uuid());
  }

  /** Hands a plane break's drops to the listeners before Drop to Inventory and bonus-drop collection take them. */
  public static final class Drops {
    @Handle(priority = EventPriority.HIGH)
    public void on(BlockDropItemEvent event) {
      if (breakingFor(event.player())) {
        publish(event.player(), event.items());
      }
    }
  }
}
