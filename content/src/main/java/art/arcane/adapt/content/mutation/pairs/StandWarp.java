package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryMoveItemEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToIntFunction;

/**
 * Speeds up brewing stands an ability cares about, the way Super Heated Brew does: a stand someone just loaded is
 * watched, and every tick round its brew time drops by the share the ability gives it. A stand that stays idle for a
 * while is let go.
 */
public final class StandWarp {
  private static final int IDLE_ROUNDS = 20;
  private final Map<BlockRef, Integer> stands = new ConcurrentHashMap<>();

  /** How much faster a stand brews: 0.2 brews 20% faster; 0 or less leaves it alone. */
  @FunctionalInterface
  public interface Speed {
    double faster(BrewingStandRef stand, UUID owner, int level);
  }

  public void watch(InventoryMoveItemEvent e) {
    if (e.destinationKind() == InventoryKind.BREWING && e.destinationBlock() != null) {
      stands.put(e.destinationBlock(), IDLE_ROUNDS);
    }
  }

  public void watch(InventoryClickEvent e) {
    if (e.viewKind() == InventoryKind.BREWING) {
      e.player().openContainerBlock().ifPresent((BlockRef block) -> stands.put(block, IDLE_ROUNDS));
    }
  }

  public void watch(BlockRef stand) {
    stands.put(stand, IDLE_ROUNDS);
  }

  public boolean idle() {
    return stands.isEmpty();
  }

  /** One round: {@code roundTicks} is the time since the last round, in ticks. */
  public void tick(int roundTicks, ToIntFunction<UUID> ownerLevel, Speed speed) {
    for (BlockRef block : stands.keySet()) {
      AdaptApi.scheduler().runAt(block.location(), () -> tick(block, roundTicks, ownerLevel, speed));
    }
  }

  private void tick(BlockRef block, int roundTicks, ToIntFunction<UUID> ownerLevel, Speed speed) {
    Optional<BrewingStandRef> found = block.brewingStand();
    UUID owner = found.isEmpty() ? null : BlockOwners.owner(block).orElse(null);
    int level = owner == null ? 0 : ownerLevel.applyAsInt(owner);
    if (found.isEmpty() || level <= 0) {
      stands.remove(block);
      return;
    }
    BrewingStandRef stand = found.get();
    if (stand.brewingTime() <= 0) {
      int left = stands.getOrDefault(block, 0);
      if (left <= 0) {
        stands.remove(block);
      } else {
        stands.put(block, left - 1);
      }
      return;
    }
    stands.put(block, IDLE_ROUNDS);
    double faster = speed.faster(stand, owner, level);
    if (faster > 0 && TimePort.current().blocksAvailable()
        && TimePort.current().accelerate(block, 1.0D + faster, Math.max(1, roundTicks))) {
      return;
    }
    int skip = (int) Math.round(roundTicks * faster);
    if (skip > 0) {
      stand.setBrewingTime(Math.max(1, stand.brewingTime() - skip));
    }
  }
}
