package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Whole-entity snapshots: a living entity saved to bytes (type, health, effects, name, owner, variant, inventory) and
 * spawned again from them. The bytes are only readable by the platform that wrote them. The caller removes the entity
 * and writes its record in the same tick, and drops the record before spawning, so an entity never exists twice.
 * Where {@link #available()} is false capture is null and spawn is null.
 */
@ApiStatus.Experimental
public interface EntitySnapshotPort {
  EntitySnapshotPort NONE = new EntitySnapshotPort() {
  };

  static EntitySnapshotPort current() {
    return Engine.port(EntitySnapshotPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /**
   * Saves {@code entity}; without {@code withEquipment} its worn and held items are left out. Players and passengers
   * are not captured (null). Does not remove the entity.
   */
  default byte @Nullable [] capture(LivingRef entity, boolean withEquipment) {
    return null;
  }

  /**
   * Spawns the saved entity at {@code at}. It keeps the saved UUID only with {@code keepUuid} and when no loaded entity
   * has it; otherwise it gets a fresh one. Null when the bytes are unreadable or the world refused the entity.
   */
  default @Nullable LivingRef spawn(byte[] snapshot, Loc at, boolean keepUuid) {
    return null;
  }
}
