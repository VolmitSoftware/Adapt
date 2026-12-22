package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Loc;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Area effect clouds. Potion contents travel through a lingering potion stack's tag, so the item ref's own conversion
 * is the only one; the cloud's potion, effects and fixed color are read back from its saved data.
 */
public final class ModCloudPort implements CloudPort {
    private static final String CLOUD_POTION = "Potion";
    private static final String CLOUD_EFFECTS = "Effects";
    private static final String CLOUD_COLOR = "Color";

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
        CompoundTag data = handle.saveWithoutId(new CompoundTag());
        CompoundTag tag = new CompoundTag();
        if (data.contains(CLOUD_POTION, Tag.TAG_STRING)) {
            tag.putString(PotionUtils.TAG_POTION, data.getString(CLOUD_POTION));
        }
        if (data.contains(CLOUD_EFFECTS, Tag.TAG_LIST)) {
            tag.put(PotionUtils.TAG_CUSTOM_POTION_EFFECTS, data.getList(CLOUD_EFFECTS, Tag.TAG_COMPOUND).copy());
        }
        if (data.contains(CLOUD_COLOR, Tag.TAG_ANY_NUMERIC)) {
            tag.putInt(PotionUtils.TAG_CUSTOM_POTION_COLOR, data.getInt(CLOUD_COLOR));
        }
        ItemStack carrier = new ItemStack(Items.LINGERING_POTION);
        carrier.setTag(tag);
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
        AreaEffectCloud cloud = new AreaEffectCloud(level, at.x(), at.y(), at.z());
        cloud.setRadius((float) radius);
        cloud.setDuration(durationTicks);
        cloud.setRadiusPerTick((float) (-radius / durationTicks));
        cloud.setWaitTime(0);
        cloud.setPotion(PotionUtils.getPotion(carrier));
        for (MobEffectInstance effect : PotionUtils.getCustomEffects(carrier)) {
            cloud.addEffect(new MobEffectInstance(effect));
        }
        CompoundTag tag = carrier.getTag();
        if (tag != null && tag.contains(PotionUtils.TAG_CUSTOM_POTION_COLOR, Tag.TAG_ANY_NUMERIC)) {
            cloud.setFixedColor(tag.getInt(PotionUtils.TAG_CUSTOM_POTION_COLOR));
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
