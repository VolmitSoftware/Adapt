package art.arcane.adapt.testkit;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.world.EntitySnapshotPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Snapshot port over {@link FakeLiving}: a capture keeps type, uuid, health, custom name and (with equipment) the
 * equipment, and the bytes are a token for that record. Spawns are {@link FakeLiving} entities added to the
 * destination {@link FakeWorld}.
 */
public final class FakeSnapshots implements EntitySnapshotPort, AutoCloseable {
  private final Map<UUID, Saved> saved = new ConcurrentHashMap<>();
  private final List<LivingRef> spawned = new CopyOnWriteArrayList<>();

  private FakeSnapshots() {
  }

  public static FakeSnapshots install() {
    FakeSnapshots port = new FakeSnapshots();
    AdaptPorts.install(EntitySnapshotPort.class, port);
    return port;
  }

  @Override
  public boolean available() {
    return true;
  }

  @Override
  public byte[] capture(LivingRef entity, boolean withEquipment) {
    if (entity == null || entity instanceof PlayerRef || !entity.isValid() || entity.vehicle() != null) {
      return null;
    }
    Map<EquipmentSlot, ItemRef> equipment = new EnumMap<>(EquipmentSlot.class);
    if (withEquipment) {
      for (EquipmentSlot slot : EquipmentSlot.values()) {
        ItemRef item = entity.equipment(slot);
        if (item != null && !item.isEmpty()) {
          equipment.put(slot, item.copy());
        }
      }
    }
    UUID token = UUID.randomUUID();
    saved.put(token, new Saved(entity.type(), entity.uuid(), entity.health(), entity.customName(), equipment));
    return ByteBuffer.allocate(16).putLong(token.getMostSignificantBits()).putLong(token.getLeastSignificantBits()).array();
  }

  @Override
  public LivingRef spawn(byte[] snapshot, Loc at, boolean keepUuid) {
    if (snapshot == null || snapshot.length != 16 || !(at.world() instanceof FakeWorld world)) {
      return null;
    }
    ByteBuffer buffer = ByteBuffer.wrap(snapshot);
    Saved record = saved.get(new UUID(buffer.getLong(), buffer.getLong()));
    if (record == null) {
      return null;
    }
    boolean taken = false;
    for (EntityRef entity : world.entities()) {
      taken |= entity.uuid().equals(record.uuid()) && entity.isValid();
    }
    UUID uuid = keepUuid && !taken ? record.uuid() : UUID.randomUUID();
    FakeLiving living = new FakeLiving(record.type(), at, uuid);
    living.setHealth(record.health());
    if (record.customName() != null) {
      living.setCustomName(record.customName(), false);
    }
    for (Map.Entry<EquipmentSlot, ItemRef> entry : record.equipment().entrySet()) {
      living.setEquipment(entry.getKey(), entry.getValue().copy());
    }
    world.add(living);
    spawned.add(living);
    return living;
  }

  /** Entities spawned from snapshots, in order. */
  public List<LivingRef> spawned() {
    return List.copyOf(spawned);
  }

  @Override
  public void close() {
    AdaptPorts.uninstall(EntitySnapshotPort.class);
  }

  private record Saved(Id type, UUID uuid, double health, String customName, Map<EquipmentSlot, ItemRef> equipment) {
  }
}
