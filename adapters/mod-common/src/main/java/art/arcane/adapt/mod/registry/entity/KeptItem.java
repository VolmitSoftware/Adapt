package art.arcane.adapt.mod.registry.entity;

import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.platform.data.NbtValues;
import art.arcane.adapt.mod.platform.item.ModItemOps;
import art.arcane.adapt.platform.data.DataValue;
import art.arcane.adapt.platform.item.ItemRef;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * The real item a thrown body stands for. It is saved with the body, so a body unloaded or saved mid-flight drops it
 * when it is loaded back instead of vanishing with it.
 */
final class KeptItem {
    private static final String KEY = "adapt_keeps";
    private static final ModItemOps ITEMS = new ModItemOps();

    private ItemStack stack = ItemStack.EMPTY;

    void set(@Nullable ItemRef item) {
        stack = item == null || item.isEmpty() ? ItemStack.EMPTY : ModRefs.item(item).copy();
    }

    boolean present() {
        return !stack.isEmpty();
    }

    /** Drops the item at the body and forgets it; false when there was none. */
    boolean drop(Entity body) {
        if (stack.isEmpty() || !(body.level() instanceof ServerLevel level)) {
            return false;
        }
        ItemEntity dropped = new ItemEntity(level, body.getX(), body.getY(), body.getZ(), stack);
        stack = ItemStack.EMPTY;
        dropped.setDefaultPickUpDelay();
        level.addFreshEntity(dropped);
        return true;
    }

    void read(CompoundTag tag) {
        Tag stored = tag.get(KEY);
        DataValue value = stored == null ? null : NbtValues.fromTag(stored);
        stack = value instanceof DataValue.StringValue text ? ModRefs.item(ITEMS.decode(text.value())) : ItemStack.EMPTY;
    }

    void write(CompoundTag tag) {
        if (!stack.isEmpty()) {
            tag.put(KEY, NbtValues.toTag(new DataValue.StringValue(ITEMS.encode(ModRefs.item(stack)))));
        }
    }
}
