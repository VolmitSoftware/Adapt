package art.arcane.adapt.testkit;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.LootPort;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A loot port over fixed tables: each table rolls its listed items, a mob roll adds one more roll per Looting level,
 * and containers and suspicious blocks report the table set on them until it is rolled. Close it to uninstall.
 */
public final class FakeLoot implements LootPort, AutoCloseable {
  private final Map<Id, List<ItemRef>> tables = new ConcurrentHashMap<>();
  private final Map<Spot, Id> containers = new ConcurrentHashMap<>();
  private final Map<Id, Id> mobTables = new ConcurrentHashMap<>();
  private final List<Id> rolled = new ArrayList<>();

  private FakeLoot() {
  }

  public static FakeLoot install() {
    FakeLoot port = new FakeLoot();
    AdaptPorts.install(LootPort.class, port);
    return port;
  }

  /** Defines what one roll of {@code table} yields. */
  public FakeLoot table(Id table, ItemRef... items) {
    tables.put(table, List.of(items));
    return this;
  }

  /** Gives the container or suspicious block an unrolled table. */
  public FakeLoot container(BlockRef block, Id table) {
    containers.put(Spot.of(block), table);
    return this;
  }

  /** The table a mob type drops from. */
  public FakeLoot mob(Id entityType, Id table) {
    mobTables.put(entityType, table);
    return this;
  }

  /** Tables rolled so far, one entry per roll, in order. */
  public List<Id> rolled() {
    synchronized (rolled) {
      return List.copyOf(rolled);
    }
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public Id lootTable(BlockRef container) {
    return container == null ? null : containers.get(Spot.of(container));
  }

  @Override
  public List<ItemRef> roll(Id lootTable, Loc at, PlayerRef looter, int luck) {
    return once(lootTable);
  }

  @Override
  public List<ItemRef> rollBrush(BlockRef suspicious, PlayerRef player) {
    Id table = suspicious == null ? null : containers.remove(Spot.of(suspicious));
    return table == null ? List.of() : once(table);
  }

  @Override
  public List<ItemRef> rollMob(LivingRef victim, PlayerRef killer, int looting) {
    Id table = victim == null ? null : mobTables.get(victim.type());
    if (table == null) {
      return List.of();
    }
    List<ItemRef> items = new ArrayList<>();
    for (int roll = 0; roll <= Math.max(0, looting); roll++) {
      items.addAll(once(table));
    }
    return items;
  }

  @Override
  public void close() {
    AdaptPorts.uninstall(LootPort.class);
  }

  private List<ItemRef> once(Id table) {
    List<ItemRef> items = table == null ? null : tables.get(table);
    if (items == null) {
      return List.of();
    }
    synchronized (rolled) {
      rolled.add(table);
    }
    List<ItemRef> copies = new ArrayList<>(items.size());
    for (ItemRef item : items) {
      copies.add(item.copy());
    }
    return copies;
  }

  private record Spot(UUID world, BlockPos pos) {
    static Spot of(BlockRef block) {
      return new Spot(block.world() == null ? null : block.world().uid(), block.pos());
    }
  }
}
