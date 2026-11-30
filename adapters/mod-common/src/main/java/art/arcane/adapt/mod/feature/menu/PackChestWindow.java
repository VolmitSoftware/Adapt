package art.arcane.adapt.mod.feature.menu;

import art.arcane.adapt.pack.surface.CarriedCursor;
import art.arcane.adapt.pack.surface.SlotFrame;
import art.arcane.adapt.pack.surface.SurfaceSession;
import art.arcane.adapt.pack.surface.SurfaceWindow;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * A pack window as a plain {@link AdaptChestMenu} over the live player inventory, with the same click rules as Adapt's
 * chest menus; a new title opens a new window, which keeps the stack on the cursor.
 */
final class PackChestWindow implements SurfaceWindow {
    private final ServerPlayer viewer;
    private final int rows;
    private SurfaceSession owner;
    private AdaptChestMenu menu;
    private boolean retired;

    private PackChestWindow(ServerPlayer viewer, int rows, SurfaceSession owner) {
        this.viewer = viewer;
        this.rows = rows;
        this.owner = owner;
    }

    /** Opens the window, or returns null when the open was refused. */
    static PackChestWindow open(ServerPlayer viewer, ChestMenu menu, List<TitleRun> title, Map<Integer, SlotFrame.Shown> frame, SurfaceSession owner) {
        PackChestWindow window = new PackChestWindow(viewer, menu.rows(), owner);
        boolean replacing = viewer.containerMenu instanceof AdaptChestMenu;
        BooleanSupplier show = () -> {
            viewer.openMenu(new SimpleMenuProvider((int containerId, Inventory inventory, Player who) -> {
                AdaptChestMenu created = AdaptChestMenu.create(containerId, inventory, menu.rows(), window::clicked, window::shifted, window::closed);
                created.setFreePlayerInventory(menu.freePlayerInventory());
                window.menu = created;
                for (Map.Entry<Integer, SlotFrame.Shown> entry : frame.entrySet()) {
                    window.set(entry.getKey(), entry.getValue());
                }
                return created;
            }, PackStacks.title(title)));
            return window.menu != null && viewer.containerMenu == window.menu;
        };
        boolean opened = replacing ? CarriedCursor.carry(new Hand(viewer), show) : show.getAsBoolean();
        return opened ? window : null;
    }

    /** The viewer's cursor and inventory, for carrying the cursor's stack into a replacing window. */
    private record Hand(ServerPlayer viewer) implements CarriedCursor.Hand<ItemStack> {
        @Override
        public ItemStack take() {
            ItemStack carried = viewer.containerMenu.getCarried();
            if (carried.isEmpty()) {
                return null;
            }
            viewer.containerMenu.setCarried(ItemStack.EMPTY);
            return carried;
        }

        @Override
        public void put(ItemStack item) {
            viewer.containerMenu.setCarried(item);
        }

        @Override
        public void stow(ItemStack item) {
            viewer.getInventory().add(item);
            if (!item.isEmpty()) {
                viewer.spawnAtLocation(viewer.level(), item);
            }
        }
    }

    private void clicked(AdaptChestMenu source, int slot, ClickKind kind) {
        if (source == menu && !retired) {
            owner.clicked(this, slot, kind);
        }
    }

    private void shifted(AdaptChestMenu source, int inventorySlot) {
        if (source == menu && !retired) {
            owner.shifted(this, inventorySlot);
        }
    }

    private void closed(AdaptChestMenu source) {
        if (source == menu && !retired) {
            retired = true;
            owner.closed(this);
        }
    }

    @Override
    public boolean canvas() {
        return false;
    }

    @Override
    public int rows() {
        return rows;
    }

    @Override
    public boolean isOpen() {
        return !retired && !viewer.hasDisconnected() && viewer.containerMenu == menu;
    }

    @Override
    public void owner(SurfaceSession session) {
        owner = session;
    }

    @Override
    public void set(int windowSlot, SlotFrame.Shown shown) {
        if (windowSlot < menu.windowSize()) {
            menu.show(windowSlot, shown == null ? ItemStack.EMPTY : PackStacks.stack(shown.icon(), shown.look()));
        }
    }

    @Override
    public void flush() {
        if (isOpen()) {
            menu.broadcastChanges();
        }
    }

    @Override
    public boolean retitlesInPlace() {
        return false;
    }

    @Override
    public void retitle(List<TitleRun> title) {
        throw new UnsupportedOperationException("chest pack windows reopen for a new title");
    }

    @Override
    public void retire(boolean restoreInventory) {
        retired = true;
        menu.markReplaced();
    }

    @Override
    public void close() {
        if (viewer.containerMenu == menu) {
            viewer.closeContainer();
        }
    }
}
