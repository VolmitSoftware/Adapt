package art.arcane.adapt.mod.feature.menu;

import art.arcane.adapt.pack.surface.SlotFrame;
import art.arcane.adapt.pack.surface.SurfaceSession;
import art.arcane.adapt.pack.surface.SurfaceWindow;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.platform.menu.ClickKind;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;

/** A pack window on a {@link PackCanvasMenu}: chest rows plus the 36 player slots, retitled in place. */
final class PackCanvasWindow implements SurfaceWindow {
    private final ServerPlayer viewer;
    private SurfaceSession owner;
    private PackCanvasMenu menu;

    private PackCanvasWindow(ServerPlayer viewer, SurfaceSession owner) {
        this.viewer = viewer;
        this.owner = owner;
    }

    /** Opens the window, or returns null when the server refused it. */
    static PackCanvasWindow open(ServerPlayer viewer, int rows, List<TitleRun> title, Map<Integer, SlotFrame.Shown> frame, SurfaceSession owner) {
        PackCanvasWindow window = new PackCanvasWindow(viewer, owner);
        viewer.openMenu(new SimpleMenuProvider((int containerId, Inventory inventory, Player who) -> {
            PackCanvasMenu created = new PackCanvasMenu(containerId, rows, viewer, window::clicked, window::closed);
            for (Map.Entry<Integer, SlotFrame.Shown> entry : frame.entrySet()) {
                created.put(entry.getKey(), PackStacks.stack(entry.getValue().icon(), entry.getValue().look()));
            }
            window.menu = created;
            return created;
        }, PackStacks.title(title)));
        return window.menu != null && viewer.containerMenu == window.menu ? window : null;
    }

    private void clicked(PackCanvasMenu source, int slot, int button, ContainerInput input) {
        ClickKind kind = AdaptChestMenu.kind(slot, source.slots.size(), button, input);
        if (source == menu && kind != null) {
            owner.clicked(this, slot, kind);
        }
    }

    private void closed(PackCanvasMenu source) {
        if (source == menu) {
            owner.closed(this);
        }
    }

    @Override
    public boolean canvas() {
        return true;
    }

    @Override
    public int rows() {
        return menu.rows();
    }

    @Override
    public boolean isOpen() {
        return !menu.retired() && !viewer.hasDisconnected() && viewer.containerMenu == menu;
    }

    @Override
    public void owner(SurfaceSession session) {
        owner = session;
    }

    @Override
    public void set(int windowSlot, SlotFrame.Shown shown) {
        menu.put(windowSlot, shown == null ? ItemStack.EMPTY : PackStacks.stack(shown.icon(), shown.look()));
    }

    @Override
    public void flush() {
        if (isOpen()) {
            menu.broadcastChanges();
        }
    }

    @Override
    public boolean retitlesInPlace() {
        return true;
    }

    @Override
    public void retitle(List<TitleRun> title) {
        if (!isOpen()) {
            return;
        }
        viewer.connection.send(new ClientboundOpenScreenPacket(menu.containerId, menu.getType(), PackStacks.title(title)));
        menu.sendAllDataToRemote();
    }

    @Override
    public void retire(boolean restoreInventory) {
        menu.retire(restoreInventory);
    }

    @Override
    public void close() {
        if (viewer.containerMenu == menu) {
            viewer.closeContainer();
        }
    }
}
