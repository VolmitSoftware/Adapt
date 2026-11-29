package art.arcane.adapt.mod.feature.menu;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A chest menu of {@code rows * 9} slots plus 36 player-row slots, all over private containers, so nothing it shows
 * or the viewer clicks reaches the real inventory. Clicks are reported, never handled. While it is open,
 * {@link #hides} keeps real inventory updates off the client; closing it resends the real inventory.
 */
public final class PackCanvasMenu extends AbstractContainerMenu {
    static final int LOWER_SLOTS = 36;
    private static final int OFFHAND_BUTTON = 40;

    @FunctionalInterface
    interface Clicks {
        void clicked(PackCanvasMenu menu, int slot, int button, ContainerInput input);
    }

    @FunctionalInterface
    interface Closes {
        void closed(PackCanvasMenu menu);
    }

    private final int rows;
    private final ServerPlayer owner;
    private final SimpleContainer top;
    private final SimpleContainer lower;
    private final Clicks clicks;
    private final Closes closes;
    private boolean retired;
    private volatile boolean guarding = true;

    PackCanvasMenu(int containerId, int rows, ServerPlayer owner, Clicks clicks, Closes closes) {
        super(AdaptChestMenu.type(rows), containerId);
        this.rows = rows;
        this.owner = owner;
        this.clicks = clicks;
        this.closes = closes;
        this.top = new SimpleContainer(rows * 9);
        this.lower = new SimpleContainer(LOWER_SLOTS);
        for (int index = 0; index < rows * 9; index++) {
            addSlot(new Locked(top, index));
        }
        for (int index = 0; index < LOWER_SLOTS; index++) {
            addSlot(new Locked(lower, index));
        }
    }

    /** True when {@code packet} would draw the real inventory over the canvas {@code player} has open. */
    public static boolean hides(ServerPlayer player, Packet<?> packet) {
        return player != null && player.containerMenu instanceof PackCanvasMenu canvas && canvas.guarding && guarded(packet);
    }

    static boolean guarded(Packet<?> packet) {
        if (packet instanceof ClientboundContainerSetSlotPacket slot) {
            return CanvasGuard.hidesSlot(slot.getContainerId(), slot.getSlot());
        }
        if (packet instanceof ClientboundSetPlayerInventoryPacket inventory) {
            return CanvasGuard.hidesInventorySlot(inventory.slot());
        }
        return packet instanceof ClientboundContainerSetContentPacket content && CanvasGuard.hidesContent(content.containerId());
    }

    int rows() {
        return rows;
    }

    ServerPlayer owner() {
        return owner;
    }

    boolean retired() {
        return retired;
    }

    void put(int windowSlot, ItemStack stack) {
        int topSize = rows * 9;
        if (windowSlot < topSize) {
            top.setItem(windowSlot, stack);
        } else if (windowSlot < topSize + LOWER_SLOTS) {
            lower.setItem(windowSlot - topSize, stack);
        }
    }

    /** Marks the menu as handed over: closing it runs no callback; {@code restoreInventory} resends the real inventory now. */
    void retire(boolean restoreInventory) {
        retired = true;
        if (restoreInventory) {
            restore();
        }
    }

    @Override
    public void clicked(int slot, int button, ContainerInput input, Player player) {
        if (input == ContainerInput.SWAP && button == OFFHAND_BUTTON) {
            resendOffhand();
        }
        clicks.clicked(this, slot, button, input);
    }

    /** The client predicted an offhand swap with a stand-in; vanilla does not correct the offhand slot on its own. */
    private void resendOffhand() {
        InventoryMenu inventory = owner.inventoryMenu;
        owner.connection.send(new ClientboundContainerSetSlotPacket(inventory.containerId, inventory.incrementStateId(),
                InventoryMenu.SHIELD_SLOT, inventory.getSlot(InventoryMenu.SHIELD_SLOT).getItem().copy()));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return false;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return false;
    }

    @Override
    public void removed(Player player) {
        // A carried stand-in would otherwise be placed into the real inventory.
        setCarried(ItemStack.EMPTY);
        super.removed(player);
        if (retired) {
            return;
        }
        retired = true;
        restore();
        closes.closed(this);
    }

    private void restore() {
        if (!guarding) {
            return;
        }
        guarding = false;
        owner.inventoryMenu.sendAllDataToRemote();
    }

    private static final class Locked extends Slot {
        private Locked(Container container, int index) {
            super(container, index, 0, 0);
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }
}
