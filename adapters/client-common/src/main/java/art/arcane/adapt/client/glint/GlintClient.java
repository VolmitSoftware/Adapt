package art.arcane.adapt.client.glint;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.platform.ModConversions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Glint overrides on entity equipment. The vanilla glint is on or off, so a fade shows as the glint switching at half
 * strength. Each tick the stacks in overridden slots are looked up again, since equipment updates replace them.
 */
public final class GlintClient {
    private static final float THRESHOLD = 0.5F;
    private static final int ENTITY_GRACE_TICKS = 40;
    private static final art.arcane.adapt.platform.entity.EquipmentSlot[] SLOTS =
            art.arcane.adapt.platform.entity.EquipmentSlot.values();
    private static final Map<Long, Entry> ENTRIES = new LinkedHashMap<>();
    private static volatile Map<ItemStack, Boolean> forced = Map.of();
    private static long ticks;

    private GlintClient() {
    }

    public static synchronized void accept(FxFrame.Glint frame) {
        long key = key(frame.entityId(), frame.slot());
        if (frame.to() < 0.0F || frame.slot() < 0 || frame.slot() >= SLOTS.length) {
            ENTRIES.remove(key);
            return;
        }
        ENTRIES.put(key, new Entry(frame.entityId(), SLOTS[frame.slot()], frame.from(), frame.to(),
                Math.max(0, frame.ticks()), ticks));
    }

    public static synchronized void tick() {
        ticks++;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || ENTRIES.isEmpty()) {
            forced = Map.of();
            return;
        }
        Map<ItemStack, Boolean> next = new IdentityHashMap<>();
        Iterator<Entry> iterator = ENTRIES.values().iterator();
        while (iterator.hasNext()) {
            Entry entry = iterator.next();
            Entity entity = level.getEntity(entry.entityId);
            EquipmentSlot slot = ModConversions.slot(entry.slot);
            if (!(entity instanceof LivingEntity living) || slot == null) {
                if (slot == null || ticks - entry.start > ENTITY_GRACE_TICKS) {
                    iterator.remove();
                }
                continue;
            }
            ItemStack stack = living.getItemBySlot(slot);
            if (entry.item != null && (stack.isEmpty() || stack.getItem() != entry.item)) {
                iterator.remove();
                continue;
            }
            if (!stack.isEmpty()) {
                entry.item = stack.getItem();
                next.put(stack, entry.strength(ticks) >= THRESHOLD);
            }
        }
        forced = next;
    }

    /** The forced glint of {@code stack}: true or false, or null to leave the item's own. */
    public static Boolean foil(ItemStack stack) {
        Map<ItemStack, Boolean> current = forced;
        return current.isEmpty() ? null : current.get(stack);
    }

    public static synchronized void reset() {
        ENTRIES.clear();
        forced = Map.of();
    }

    static float strength(float from, float to, int length, long age) {
        if (length <= 0 || age >= length) {
            return to;
        }
        return from + (to - from) * Math.max(0L, age) / (float) length;
    }

    private static long key(int entityId, int slot) {
        return ((long) entityId << 8) | (slot & 0xFF);
    }

    private static final class Entry {
        private final int entityId;
        private final art.arcane.adapt.platform.entity.EquipmentSlot slot;
        private final float from;
        private final float to;
        private final int length;
        private final long start;
        private Item item;

        private Entry(int entityId, art.arcane.adapt.platform.entity.EquipmentSlot slot, float from, float to,
                      int length, long start) {
            this.entityId = entityId;
            this.slot = slot;
            this.from = from;
            this.to = to;
            this.length = length;
            this.start = start;
        }

        private float strength(long now) {
            return GlintClient.strength(from, to, length, now - start);
        }
    }
}
