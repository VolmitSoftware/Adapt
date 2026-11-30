package art.arcane.adapt.mod.platform.entity;

import art.arcane.adapt.mod.feature.loader.LoaderInventory;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.InventoryRoom;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.item.ItemRef;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Player inventory with Bukkit slot numbers, which match the vanilla inventory: 0-8 hotbar, 9-35
 * main, 36 feet, 37 legs, 38 chest, 39 head, 40 off hand.
 */
public final class ModPlayerInventoryRef extends ModInventoryRef implements PlayerInventoryRef {
    private static final int SIZE = 41;
    private final ModPlayerRef player;
    private final InventoryRoom room = new InventoryRoom();

    public ModPlayerInventoryRef(ModPlayerRef player) {
        super(() -> player.handle().getInventory());
        this.player = player;
    }

    private Inventory inventory() {
        return player.handle().getInventory();
    }

    @Override
    protected int storageSize() {
        return Inventory.INVENTORY_SIZE;
    }

    @Override
    public int size() {
        return SIZE;
    }

    /** Adds through the inventory's own insertion, which inventory mods extend, without vanilla's creative-mode voiding. */
    @Override
    public List<ItemRef> addItem(ItemRef item) {
        if (item == null || item.isEmpty()) {
            return List.of();
        }
        ServerPlayer handle = player.handle();
        Inventory inventory = handle.getInventory();
        ItemStack remaining = ModRefs.item(item).copy();
        Abilities abilities = handle.getAbilities();
        boolean instabuild = abilities.instabuild;
        abilities.instabuild = false;
        try {
            inventory.add(remaining);
        } finally {
            abilities.instabuild = instabuild;
        }
        changed(inventory);
        return remaining.isEmpty() ? List.of() : List.of(ModRefs.item(remaining));
    }

    /**
     * Room in the real player container: the loader's item handler when it offers one, else every non-equipment slot,
     * including storage that inventory mods add past the vanilla slots. The off-hand stack takes its share first, as
     * vanilla insertion does.
     */
    @Override
    public int remainingAfterAdd(ItemRef item) {
        if (item == null || item.isEmpty()) {
            return 0;
        }
        ItemStack stack = ModRefs.item(item);
        ServerPlayer handle = player.handle();
        Inventory inventory = handle.getInventory();
        int amount = stack.getCount();
        if (!inventory.getItem(Inventory.SLOT_OFFHAND).isEmpty()) {
            amount -= Math.min(amount, Math.max(0, accepts(inventory, Inventory.SLOT_OFFHAND, stack)));
        }
        long stamp = ((long) handle.level().getServer().getTickCount() << 32) | (inventory.getTimesChanged() & 0xFFFFFFFFL);
        int loader = LoaderInventory.remainingAfterAdd(handle, stack, amount, room, stamp);
        if (loader >= 0) {
            return loader;
        }
        int items = inventory.items.size();
        int equipment = inventory.armor.size() + inventory.offhand.size();
        int storage = inventory.getContainerSize() - equipment;
        return room.remaining(storage, amount,
            (int index, int wanted) -> accepts(inventory, index < items ? index : index + equipment, stack), stack.getItem(), stamp);
    }

    /** Sends the change to the client at once, as Bukkit's player inventory does, instead of at the next player tick. */
    @Override
    protected void changed(Container target) {
        super.changed(target);
        player.handle().inventoryMenu.broadcastChanges();
    }

    @Override
    public ItemRef mainHand() {
        return ModRefs.item(inventory().getSelected());
    }

    @Override
    public void setMainHand(ItemRef item) {
        Inventory inventory = inventory();
        inventory.setItem(inventory.selected, copy(item));
        changed(inventory);
    }

    @Override
    public ItemRef offHand() {
        return ModRefs.item(player.handle().getOffhandItem());
    }

    @Override
    public void setOffHand(ItemRef item) {
        player.handle().setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, copy(item));
        changed(inventory());
    }

    @Override
    public ItemRef armor(EquipmentSlot slot) {
        net.minecraft.world.entity.EquipmentSlot vanilla = ModConversions.slot(slot);
        return ModRefs.item(vanilla == null ? ItemStack.EMPTY : player.handle().getItemBySlot(vanilla));
    }

    @Override
    public void setArmor(EquipmentSlot slot, ItemRef item) {
        net.minecraft.world.entity.EquipmentSlot vanilla = ModConversions.slot(slot);
        if (vanilla == null) {
            return;
        }
        player.handle().setItemSlot(vanilla, copy(item));
        changed(inventory());
    }

    @Override
    public int heldSlot() {
        return inventory().selected;
    }

    @Override
    public void setHeldSlot(int slot) {
        if (!Inventory.isHotbarSlot(slot)) {
            return;
        }
        ServerPlayer handle = player.handle();
        handle.getInventory().selected = slot;
        handle.connection.send(new ClientboundSetCarriedItemPacket(slot));
    }

    @Override
    public ItemRef cursor() {
        return ModRefs.item(player.handle().containerMenu.getCarried());
    }

    @Override
    public void setCursor(ItemRef item) {
        ServerPlayer handle = player.handle();
        handle.containerMenu.setCarried(copy(item));
        handle.containerMenu.broadcastChanges();
    }

    private static ItemStack copy(ItemRef item) {
        return item == null ? ItemStack.EMPTY : ModRefs.item(item).copy();
    }
}
