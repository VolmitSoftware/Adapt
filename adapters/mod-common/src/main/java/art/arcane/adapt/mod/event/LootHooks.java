package art.arcane.adapt.mod.event;

import art.arcane.adapt.mod.platform.Compat;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.item.ItemRef;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Container loot rolled for a player, posted as Paper posts LootGenerateEvent. The fill names its params
 * first and the roll posts with the rolled items, so handlers can edit what lands in the container.
 */
public final class LootHooks {
    private static final ThreadLocal<LootParams> FILLING = new ThreadLocal<>();

    private LootHooks() {
    }

    /** A loot table is about to fill a container; only rolls a player triggered by opening it are posted. */
    public static void filling(LootParams params) {
        if (ModEvents.listening(PlayerLootGenerateEvent.class)) {
            FILLING.set(params);
        }
    }

    /** The items the fill rolled. Handler edits to the event's loot list replace them in place. */
    public static void rolled(List<ItemStack> items) {
        LootParams params = FILLING.get();
        FILLING.remove();
        if (params == null) {
            return;
        }
        Entity opener = Compat.lootEntity(params);
        Vec3 origin = Compat.lootOrigin(params);
        if (!(opener instanceof ServerPlayer player) || origin == null) {
            return;
        }
        PlayerLootGenerateEvent event = new PlayerLootGenerateEvent(ModRefs.player(player),
            ModEvents.loc(player, origin.x, origin.y, origin.z, 0F, 0F));
        List<ItemRef> loot = new ArrayList<>(items.size());
        for (ItemStack item : items) {
            loot.add(ModRefs.item(item));
        }
        event.setLoot(null, loot);
        ModEvents.post(event);
        items.clear();
        for (ItemRef item : event.loot()) {
            ItemStack stack = ModRefs.item(item);
            if (!stack.isEmpty()) {
                items.add(stack);
            }
        }
    }
}
