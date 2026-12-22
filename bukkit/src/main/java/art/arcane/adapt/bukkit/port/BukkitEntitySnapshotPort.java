package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.world.EntitySnapshotPort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Loc;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntitySnapshot;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.EntityEquipment;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Snapshots through Bukkit's {@link EntitySnapshot} (1.20.2+). The bytes are one flag byte (equipment kept) and the
 * snapshot's SNBT. Bukkit snapshots carry no UUID, so a spawned entity always gets a fresh one and {@code keepUuid} has
 * no effect here.
 */
public final class BukkitEntitySnapshotPort implements EntitySnapshotPort {
  private static volatile boolean supported = true;
  private static volatile boolean spawnAtSupported = true;

  @Override
  public boolean available() {
    return supported;
  }

  @Override
  public byte[] capture(LivingRef entity, boolean withEquipment) {
    LivingEntity handle = entity == null ? null : BukkitRefs.living(entity);
    if (handle == null || handle instanceof Player || !handle.isValid() || handle.isInsideVehicle() || !supported) {
      return null;
    }
    try {
      EntitySnapshot snapshot = handle.createSnapshot();
      if (snapshot == null) {
        return null;
      }
      byte[] text = snapshot.getAsString().getBytes(StandardCharsets.UTF_8);
      byte[] out = new byte[text.length + 1];
      out[0] = (byte) (withEquipment ? 1 : 0);
      System.arraycopy(text, 0, out, 1, text.length);
      return out;
    } catch (NoSuchMethodError | NoClassDefFoundError absent) {
      supported = false;
      return null;
    }
  }

  @Override
  public LivingRef spawn(byte[] snapshot, Loc at, boolean keepUuid) {
    Location location = at == null ? null : BukkitRefs.location(at);
    if (snapshot == null || snapshot.length < 2 || location == null || !supported) {
      return null;
    }
    boolean withEquipment = snapshot[0] == 1;
    String text = new String(Arrays.copyOfRange(snapshot, 1, snapshot.length), StandardCharsets.UTF_8);
    try {
      EntitySnapshot parsed = Bukkit.getEntityFactory().createEntitySnapshot(text);
      Entity created = withEquipment ? parsed.createEntity(location) : spawnBare(parsed, location);
      return created instanceof LivingEntity living ? BukkitRefs.living(living) : discard(created);
    } catch (IllegalArgumentException unreadable) {
      return null;
    } catch (NoSuchMethodError | NoClassDefFoundError absent) {
      supported = false;
      return null;
    }
  }

  /** Paper builds the entity unspawned, so the equipment is gone before anyone sees it; Spigot strips it after spawn. */
  private static Entity spawnBare(EntitySnapshot parsed, Location location) {
    if (spawnAtSupported) {
      try {
        Entity built = parsed.createEntity(location.getWorld());
        strip(built);
        return built.spawnAt(location, CreatureSpawnEvent.SpawnReason.CUSTOM) ? built : null;
      } catch (NoSuchMethodError absent) {
        spawnAtSupported = false;
      }
    }
    Entity spawned = parsed.createEntity(location);
    strip(spawned);
    return spawned;
  }

  private static void strip(Entity entity) {
    if (entity instanceof LivingEntity living) {
      EntityEquipment equipment = living.getEquipment();
      if (equipment != null) {
        equipment.clear();
      }
    }
  }

  private static LivingRef discard(Entity created) {
    if (created != null && created.isValid()) {
      created.remove();
    }
    return null;
  }
}
