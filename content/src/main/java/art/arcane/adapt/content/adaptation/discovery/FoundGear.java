package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.item.ItemRef;

import java.util.List;
import java.util.Set;

/**
 * The found tag: gear a natural mob spawned wearing or holding, and gear rolled in a natural loot chest. Picked-up or
 * crafted gear never carries it.
 */
public final class FoundGear {
  static final DataKey<Byte> FOUND = DataKey.adapt("found", DataCodecs.BYTE);
  private static final Set<CreatureSpawnEvent.Reason> NATURAL = Set.of(CreatureSpawnEvent.Reason.NATURAL,
      CreatureSpawnEvent.Reason.CHUNK_GEN, CreatureSpawnEvent.Reason.JOCKEY, CreatureSpawnEvent.Reason.REINFORCEMENTS,
      CreatureSpawnEvent.Reason.VILLAGE_INVASION);

  private FoundGear() {
  }

  /** Tags gear as found; items without durability are left alone. */
  public static void mark(ItemRef item) {
    if (item != null && !item.isEmpty() && item.maxDamage() > 0) {
      item.data().set(FOUND, (byte) 1);
    }
  }

  public static boolean isFound(ItemRef item) {
    return item != null && !item.isEmpty() && item.data().has(FOUND);
  }

  /** Tags the gear a mob spawned with when the spawn is natural; spawners, eggs and breeding never count. */
  public static void markSpawned(LivingRef mob, CreatureSpawnEvent.Reason reason) {
    if (mob instanceof PlayerRef || !NATURAL.contains(reason)) {
      return;
    }
    for (EquipmentSlot slot : EquipmentSlot.values()) {
      ItemRef item = mob.equipment(slot);
      if (item != null && !item.isEmpty() && item.maxDamage() > 0 && !item.data().has(FOUND)) {
        mark(item);
        mob.setEquipment(slot, item);
      }
    }
  }

  /** Tags the gear in a natural loot roll; runs before other listeners add their own items to the list. */
  public static void markLoot(List<ItemRef> loot) {
    for (ItemRef item : loot) {
      mark(item);
    }
  }
}
