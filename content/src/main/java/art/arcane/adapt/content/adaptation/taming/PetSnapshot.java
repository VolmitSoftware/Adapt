package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.world.EntitySnapshotPort;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A saved pet that can be brought back once. Every pet carries a revive token in its data; the token is written before
 * the capture, so it is part of the saved entity, and it is stamped again on the pet a spawn brings back. The caller
 * removes the pet and stores the snapshot in the same tick.
 */
public final class PetSnapshot {
  public static final DataKey<UUID> TOKEN = DataKey.adapt("taming_revive_token", DataCodecs.UUID_STRING);

  private final UUID token;
  private final @Nullable UUID owner;
  private final Id type;
  private final byte[] entity;
  private final AtomicBoolean spent = new AtomicBoolean();

  private PetSnapshot(UUID token, @Nullable UUID owner, Id type, byte[] entity) {
    this.token = token;
    this.owner = owner;
    this.type = type;
    this.entity = entity;
  }

  /**
   * Saves {@code pet} with its revive token. Worn and held items are kept only with {@code withEquipment}. Null when the
   * platform cannot save entities or refuses this one (players, riders).
   */
  public static @Nullable PetSnapshot capture(LivingRef pet, boolean withEquipment) {
    EntitySnapshotPort port = EntitySnapshotPort.current();
    if (!port.available() || pet instanceof PlayerRef) {
      return null;
    }
    UUID token = token(pet);
    byte[] entity = port.capture(pet, withEquipment);
    if (entity == null) {
      return null;
    }
    return new PetSnapshot(token, pet.tameOwner(), pet.type(), entity);
  }

  /** The pet's revive token, created and written to its data on first ask. */
  public static UUID token(LivingRef pet) {
    UUID token = pet.data().get(TOKEN);
    if (token == null) {
      token = UUID.randomUUID();
      pet.data().set(TOKEN, token);
    }
    return token;
  }

  /** The revive token an entity carries, without creating one. */
  public static @Nullable UUID tokenOf(EntityRef entity) {
    return entity.data().get(TOKEN);
  }

  /** Reads a snapshot written by {@link #encode()}; null for bytes it cannot read. */
  public static @Nullable PetSnapshot decode(byte[] bytes) {
    try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
      UUID token = new UUID(in.readLong(), in.readLong());
      UUID owner = in.readBoolean() ? new UUID(in.readLong(), in.readLong()) : null;
      Id type = Id.tryParse(in.readUTF());
      int length = in.readInt();
      if (type == null || length <= 0 || length > in.available()) {
        return null;
      }
      byte[] entity = in.readNBytes(length);
      return new PetSnapshot(token, owner, type, entity);
    } catch (IOException e) {
      return null;
    }
  }

  /** The snapshot as bytes for player data or item data. */
  public byte[] encode() {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream(entity.length + 64);
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      out.writeLong(token.getMostSignificantBits());
      out.writeLong(token.getLeastSignificantBits());
      out.writeBoolean(owner != null);
      if (owner != null) {
        out.writeLong(owner.getMostSignificantBits());
        out.writeLong(owner.getLeastSignificantBits());
      }
      out.writeUTF(type.toString());
      out.writeInt(entity.length);
      out.write(entity);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
    return bytes.toByteArray();
  }

  /**
   * Brings the pet back at {@code at} for {@code owner} with a fresh UUID and the same revive token. Refused (null)
   * when the pet had another owner, when this snapshot was already spawned, or when the world refused the entity.
   */
  public @Nullable LivingRef spawn(Loc at, PlayerRef owner) {
    if (this.owner != null && !this.owner.equals(owner.uuid())) {
      return null;
    }
    if (!spent.compareAndSet(false, true)) {
      return null;
    }
    LivingRef pet = EntitySnapshotPort.current().spawn(entity, at, false);
    if (pet == null) {
      spent.set(false);
      return null;
    }
    pet.data().set(TOKEN, token);
    if (this.owner != null && pet.tameOwner() == null) {
      AdaptApi.platform().host().animals().tame(pet, owner);
    }
    return pet;
  }

  public UUID token() {
    return token;
  }

  public @Nullable UUID owner() {
    return owner;
  }

  public Id type() {
    return type;
  }

  public boolean spent() {
    return spent.get();
  }
}
