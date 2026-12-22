package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.ItemWear;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Restores pickaxe durability for a mined block. The repair waits for the wear of that block: it cancels that wear when
 * it arrives, or repairs the held slot a tick later when it never does.
 */
public final class PickaxeRepair {
  private static final Map<UUID, Long> PAUSED = new ConcurrentHashMap<>();

  private final Map<UUID, PendingRepair> pendingRepairs;
  private final Repaired onRepaired;

  public PickaxeRepair(Map<UUID, PendingRepair> pendingRepairs, Repaired onRepaired) {
    this.pendingRepairs = pendingRepairs;
    this.onRepaired = onRepaired;
  }

  /**
   * Holds back every mining repair (Eternal Pick, Repair Rhythm) for the player until {@code untilMillis}, wall-clock
   * time. A later call replaces the earlier one.
   */
  public static void pause(PlayerRef player, long untilMillis) {
    long now = System.currentTimeMillis();
    PAUSED.values().removeIf((Long until) -> until <= now);
    if (untilMillis > now) {
      PAUSED.put(player.uuid(), untilMillis);
    } else {
      PAUSED.remove(player.uuid());
    }
  }

  public static boolean paused(PlayerRef player) {
    Long until = PAUSED.get(player.uuid());
    if (until == null) {
      return false;
    }
    if (until > System.currentTimeMillis()) {
      return true;
    }
    PAUSED.remove(player.uuid(), until);
    return false;
  }

  /** Queues a repair of {@code restore} points to {@code hand} for mining {@code block}; nothing while paused. */
  public void queue(PlayerRef p, ItemRef hand, int restore, BlockRef block) {
    if (paused(p)) {
      return;
    }
    UUID playerId = p.uuid();
    PendingRepair pending = new PendingRepair(p.inventory().heldSlot(), hand.copy(), restore, block);
    pendingRepairs.put(playerId, pending);
    AdaptApi.scheduler().runEntity(p, () -> applyDeferredRepair(p, playerId, pending), 1);
  }

  public void onItemDamage(PlayerItemDamageEvent e) {
    PlayerRef p = e.player();
    UUID playerId = p.uuid();
    PendingRepair pending = pendingRepairs.get(playerId);
    if (pending == null || !sameRepairTarget(pending.item(), e.item())) {
      return;
    }

    pendingRepairs.remove(playerId, pending);
    int restored = repair(e.item(), pending.restore());
    if (restored <= 0) {
      return;
    }

    e.setCancelled(true);
    onRepaired.repaired(p, restored, pending.block());
  }

  public static int repairedDamage(int damage, int restore) {
    return Math.max(0, damage - Math.max(0, restore));
  }

  public static boolean sameRepairTarget(ItemRef expected, ItemRef actual) {
    if (expected == null || actual == null || !expected.type().equals(actual.type())) {
      return false;
    }

    ItemRef expectedCopy = expected.copy();
    ItemRef actualCopy = actual.copy();
    expectedCopy.setDamage(0);
    actualCopy.setDamage(0);
    return expectedCopy.isSimilar(actualCopy);
  }

  private void applyDeferredRepair(PlayerRef p, UUID playerId, PendingRepair pending) {
    if (!pendingRepairs.remove(playerId, pending)) {
      return;
    }

    ItemRef item = p.inventory().item(pending.slot());
    if (!sameRepairTarget(pending.item(), item)) {
      return;
    }

    int damage = item.damage();
    int remaining = repairedDamage(damage, pending.restore());
    if (remaining < damage && ItemWear.setDamage(p, pending.slot(), remaining)) {
      onRepaired.repaired(p, damage - remaining, pending.block());
    }
  }

  private int repair(ItemRef item, int requested) {
    if (item == null || item.isEmpty()) {
      return 0;
    }

    int damage = item.damage();
    int remainingDamage = repairedDamage(damage, requested);
    int restored = damage - remainingDamage;
    if (restored <= 0) {
      return 0;
    }

    item.setDamage(remainingDamage);
    return restored;
  }

  public record PendingRepair(int slot, ItemRef item, int restore, BlockRef block) {
  }

  /** Called once a queued repair lands, with the points restored and the mined block that earned them. */
  @FunctionalInterface
  public interface Repaired {
    void repaired(PlayerRef player, int restored, BlockRef block);
  }
}
