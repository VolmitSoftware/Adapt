package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Loc;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.TagValueOutput;

import java.util.Optional;

/**
 * Area effect clouds. Potion contents travel through a lingering potion stack, so the item ref's own conversion is the
 * only one; the cloud keeps its contents private, so they are read back from its saved data.
 */
public final class ModCloudPort implements CloudPort {
    private static final String POTION_TAG = "potion_contents";

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public double radius(EntityRef cloud) {
        AreaEffectCloud handle = cloud(cloud);
        return handle == null ? 0.0D : handle.getRadius();
    }

    @Override
    public void setRadius(EntityRef cloud, double radius) {
        AreaEffectCloud handle = cloud(cloud);
        if (handle != null && Double.isFinite(radius)) {
            handle.setRadius((float) Math.max(0.0D, radius));
        }
    }

    @Override
    public void setRadiusPerTick(EntityRef cloud, double perTick) {
        AreaEffectCloud handle = cloud(cloud);
        if (handle != null && Double.isFinite(perTick)) {
            handle.setRadiusPerTick((float) perTick);
        }
    }

    @Override
    public int durationTicks(EntityRef cloud) {
        AreaEffectCloud handle = cloud(cloud);
        return handle == null ? 0 : handle.getDuration();
    }

    @Override
    public void setDurationTicks(EntityRef cloud, int ticks) {
        AreaEffectCloud handle = cloud(cloud);
        if (handle != null) {
            handle.setDuration(Math.max(0, ticks));
        }
    }

    @Override
    public PotionContents contents(EntityRef cloud) {
        AreaEffectCloud handle = cloud(cloud);
        if (handle == null) {
            return PotionContents.EMPTY;
        }
        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, handle.registryAccess());
        handle.saveWithoutId(output);
        CompoundTag data = output.buildResult();
        Tag saved = data.get(POTION_TAG);
        if (saved == null) {
            return PotionContents.EMPTY;
        }
        Optional<net.minecraft.world.item.alchemy.PotionContents> decoded = net.minecraft.world.item.alchemy.PotionContents.CODEC
            .parse(handle.registryAccess().createSerializationContext(NbtOps.INSTANCE), saved).result();
        if (decoded.isEmpty()) {
            return PotionContents.EMPTY;
        }
        ItemStack carrier = new ItemStack(Items.LINGERING_POTION);
        carrier.set(DataComponents.POTION_CONTENTS, decoded.get());
        return ModRefs.item(carrier).potionContents().orElse(PotionContents.EMPTY);
    }

    @Override
    public EntityRef spawnCloud(Loc at, PotionContents contents, double radius, int durationTicks, EntityRef source) {
        ServerLevel level = at == null ? null : ModRefs.world(at.world());
        if (level == null || contents == null || durationTicks <= 0 || !Double.isFinite(radius) || radius <= 0.0D) {
            return null;
        }
        ItemStack carrier = new ItemStack(Items.LINGERING_POTION);
        ModRefs.item(carrier).setPotionContents(contents);
        net.minecraft.world.item.alchemy.PotionContents potion = carrier.get(DataComponents.POTION_CONTENTS);
        AreaEffectCloud cloud = new AreaEffectCloud(level, at.x(), at.y(), at.z());
        cloud.setRadius((float) radius);
        cloud.setDuration(durationTicks);
        cloud.setRadiusPerTick((float) (-radius / durationTicks));
        cloud.setWaitTime(0);
        if (potion != null) {
            cloud.setPotionContents(potion);
        }
        Entity owner = source == null ? null : ModRefs.entity(source);
        if (owner instanceof LivingEntity living) {
            cloud.setOwner(living);
        }
        return level.addFreshEntity(cloud) ? ModRefs.entity(cloud) : null;
    }

    private static AreaEffectCloud cloud(EntityRef cloud) {
        return cloud != null && ModRefs.entity(cloud) instanceof AreaEffectCloud handle ? handle : null;
    }
}
