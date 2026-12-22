package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.EntitySnapshotPort;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Living entities saved as one flag byte (1 when equipment was kept) followed by their saved data as SNBT, with the
 * type id added and riders and leash left out. The saved data carries the UUID; a spawn keeps it only when asked and
 * no live entity holds it.
 */
public final class ModEntitySnapshotPort implements EntitySnapshotPort {
    private static final String ID = "id";
    private static final List<String> DETACHED = List.of("Passengers", "leash", "Leash");
    private static final List<String> EQUIPMENT = List.of("equipment", "drop_chances", "ArmorItems", "HandItems",
        "ArmorDropChances", "HandDropChances", "body_armor_item", "body_armor_drop_chance");

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public byte[] capture(LivingRef entity, boolean withEquipment) {
        LivingEntity handle = entity == null ? null : ModRefs.living(entity);
        if (handle == null || handle instanceof Player || handle.isRemoved() || handle.isPassenger()) {
            return null;
        }
        CompoundTag data = save(handle);
        data.putString(ID, EntityType.getKey(handle.getType()).toString());
        DETACHED.forEach(data::remove);
        if (!withEquipment) {
            EQUIPMENT.forEach(data::remove);
        }
        byte[] text = data.toString().getBytes(StandardCharsets.UTF_8);
        byte[] snapshot = new byte[text.length + 1];
        snapshot[0] = (byte) (withEquipment ? 1 : 0);
        System.arraycopy(text, 0, snapshot, 1, text.length);
        return snapshot;
    }

    @Override
    public LivingRef spawn(byte[] snapshot, Loc at, boolean keepUuid) {
        ServerLevel level = at == null ? null : ModRefs.world(at.world());
        if (snapshot == null || snapshot.length < 2 || level == null) {
            return null;
        }
        CompoundTag data = parse(new String(Arrays.copyOfRange(snapshot, 1, snapshot.length), StandardCharsets.UTF_8));
        Id typeId = data == null ? null : Id.tryParse(data.getStringOr(ID, ""));
        Optional<EntityType<?>> type = typeId == null ? Optional.empty()
            : BuiltInRegistries.ENTITY_TYPE.getOptional(ModConversions.identifier(typeId)).map((EntityType<?> found) -> found);
        if (type.isEmpty()) {
            return null;
        }
        Entity created = type.get().create(level, EntitySpawnReason.COMMAND);
        if (!(created instanceof LivingEntity living)) {
            return null;
        }
        UUID fresh = living.getUUID();
        load(living, level, data);
        if (!keepUuid || level.getEntity(living.getUUID()) != null) {
            living.setUUID(fresh);
        }
        living.snapTo(at.x(), at.y(), at.z(), at.yaw(), at.pitch());
        living.setYHeadRot(at.yaw());
        return level.addFreshEntity(living) ? ModRefs.living(living) : null;
    }

    private static CompoundTag save(LivingEntity entity) {
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        entity.saveWithoutId(output);
        return output.buildResult();
    }

    private static void load(LivingEntity entity, ServerLevel level, CompoundTag data) {
        data.remove(ID);
        entity.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data));
    }

    private static CompoundTag parse(String text) {
        try {
            return TagParser.parseCompoundFully(text);
        } catch (CommandSyntaxException malformed) {
            return null;
        }
    }
}
