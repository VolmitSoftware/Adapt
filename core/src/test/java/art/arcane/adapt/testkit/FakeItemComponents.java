package art.arcane.adapt.testkit;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.ItemComponentPort;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Item component port that keeps blocks_attacks stamps and crossbow loads per item instance. Only
 * {@code minecraft:crossbow} takes a load.
 */
public final class FakeItemComponents implements ItemComponentPort, AutoCloseable {
  private static final Id CROSSBOW = Id.minecraft("crossbow");

  private final Map<ItemRef, BlocksAttacksSpec> blocking = new IdentityHashMap<>();
  private final Map<ItemRef, List<ItemRef>> loads = new IdentityHashMap<>();

  private FakeItemComponents() {
  }

  public static FakeItemComponents install() {
    FakeItemComponents port = new FakeItemComponents();
    AdaptPorts.install(ItemComponentPort.class, port);
    return port;
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public boolean blocksAttacks(ItemRef item, BlocksAttacksSpec spec) {
    if (item == null || item.isEmpty()) {
      return false;
    }
    if (spec == null) {
      blocking.remove(item);
    } else {
      blocking.put(item, spec);
    }
    return true;
  }

  /** The blocks_attacks stamp on this item instance, or null. */
  public BlocksAttacksSpec blocking(ItemRef item) {
    return blocking.get(item);
  }

  @Override
  public List<ItemRef> chargedProjectiles(ItemRef crossbow) {
    List<ItemRef> load = crossbow == null ? null : loads.get(crossbow);
    return load == null ? List.of() : load.stream().map(ItemRef::copy).toList();
  }

  @Override
  public boolean setChargedProjectiles(ItemRef crossbow, List<ItemRef> projectiles) {
    if (crossbow == null || !CROSSBOW.equals(crossbow.type())) {
      return false;
    }
    loads.put(crossbow, projectiles.stream().map(ItemRef::copy).toList());
    return true;
  }

  @Override
  public void close() {
    AdaptPorts.uninstall(ItemComponentPort.class);
  }
}
