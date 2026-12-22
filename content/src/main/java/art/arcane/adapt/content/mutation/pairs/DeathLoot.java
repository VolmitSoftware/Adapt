package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The death drops an ability may copy. Gear a mob picked up or was handed (drop chance above 1, always dropped) is
 * left out, so feeding a mob a stack never duplicates it; gear it never drops is not among the drops to begin with.
 * Vanilla empties the equipment slots it drops before the death event on some platforms, so the gear is read from the
 * killing blow, which the owner passes to {@link #lethal} for the victims it cares about.
 */
public final class DeathLoot {
  private final Map<UUID, List<ItemRef>> withheld = new ConcurrentHashMap<>();

  /** Notes the gear to leave out when this hit kills the victim. */
  public void lethal(EntityDamageEvent e) {
    if (!e.isCancelled() && e.entity() instanceof LivingRef victim && !(victim instanceof PlayerRef)
        && e.finalDamage() >= victim.health()) {
      withheld.put(victim.uuid(), withheld(victim));
    }
  }

  /** The drops of this death that may be copied; forgets what was noted for the victim. */
  public List<ItemRef> copyable(EntityDeathEvent e) {
    List<ItemRef> left = withheld.remove(e.entity().uuid());
    if (e.entity() instanceof PlayerRef) {
      return List.of();
    }
    if (left == null) {
      left = withheld(e.entity());
    }
    List<ItemRef> pool = new ArrayList<>(e.drops());
    for (ItemRef gear : left) {
      Iterator<ItemRef> drops = pool.iterator();
      while (drops.hasNext()) {
        ItemRef drop = drops.next();
        if (drop != null && drop.amount() == gear.amount() && drop.isSimilar(gear)) {
          drops.remove();
          break;
        }
      }
    }
    pool.removeIf((ItemRef drop) -> drop == null || drop.isEmpty());
    return pool;
  }

  /** Empties the death of every drop and all its XP. */
  public static void clear(EntityDeathEvent e) {
    e.drops().clear();
    e.setDroppedExp(0);
  }

  public void forget(UUID victim) {
    withheld.remove(victim);
  }

  public void clear() {
    withheld.clear();
  }

  private static List<ItemRef> withheld(LivingRef victim) {
    List<ItemRef> gear = new ArrayList<>();
    for (EquipmentSlot slot : EquipmentSlot.values()) {
      ItemRef item = victim.equipment(slot);
      if (item != null && !item.isEmpty() && victim.equipmentDropChance(slot) > 1F) {
        gear.add(item.copy());
      }
    }
    return gear;
  }
}
