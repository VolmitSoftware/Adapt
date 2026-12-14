package art.arcane.adapt.client.skin;

import art.arcane.adapt.client.protocol.SkinView;
import art.arcane.adapt.client.state.ClientActions;
import art.arcane.adapt.client.ui.MinecraftScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;

/**
 * Opens a waiting skin's chest, shulker box, dispenser or hopper as a {@link SkinScreen}, from the client mixin on {@code MenuScreens.create}. The menu is
 * built exactly as vanilla builds it for the same packet, so the container type, slots and clicks stay vanilla.
 */
public final class SkinScreens {
    private static SkinBinding binding;
    private static ClientActions actions;

    private SkinScreens() {
    }

    public static void install(SkinBinding installed, ClientActions clientActions) {
        binding = Objects.requireNonNull(installed, "installed");
        actions = Objects.requireNonNull(clientActions, "clientActions");
    }

    public static SkinBinding binding() {
        return binding;
    }

    /** Called for every container the server opens; true when it opened the skinned screen in vanilla's place. */
    public static boolean open(MenuType<?> type, Minecraft minecraft, int containerId, Component title) {
        SkinBinding current = binding;
        LocalPlayer player = minecraft.player;
        if (current == null || player == null) {
            return false;
        }
        SkinPlan.Window window = window(type);
        SkinScreen previous = MinecraftScreens.current(minecraft) instanceof SkinScreen shown
                && sameContainer(shown.getMenu(), player.containerMenu, type, containerId) ? shown : null;
        SkinView skin = current.claim(window, previous, minecraft.level);
        if (skin == null) {
            return false;
        }
        AbstractContainerMenu menu = type.create(containerId, player.getInventory());
        SkinScreen screen = new SkinScreen(menu, player.getInventory(), title, skin, window);
        player.containerMenu = menu;
        MinecraftScreens.show(screen);
        return true;
    }

    static boolean sameContainer(AbstractContainerMenu visible, AbstractContainerMenu active, MenuType<?> type, int containerId) {
        return visible == active && visible.containerId == containerId && visible.getType() == type;
    }

    /** The item in {@code menu}'s slot, null when the slot is empty or missing. */
    static Object holding(AbstractContainerMenu menu, int slot) {
        if (slot < 0 || slot >= menu.slots.size()) {
            return null;
        }
        ItemStack stack = menu.getSlot(slot).getItem();
        return stack.isEmpty() ? null : stack.getItem();
    }

    static void shown(SkinScreen screen) {
        binding.shown(screen, Minecraft.getInstance().level);
    }

    /** Sends a field's text for the open skin. */
    static void input(int skinId, int slot, String text) {
        ClientActions current = actions;
        if (current != null) {
            current.skinInput(skinId, slot, text);
        }
    }

    /**
     * The window of a vanilla generic chest, shulker box, dispenser or hopper type, null for every other container: those
     * keep their own screen under the kit header ({@code MenuHeaderClient}).
     */
    static SkinPlan.Window window(MenuType<?> type) {
        if (type == MenuType.GENERIC_3x3) {
            return SkinPlan.Window.DISPENSER;
        }
        if (type == MenuType.HOPPER) {
            return SkinPlan.Window.HOPPER;
        }
        if (type == MenuType.SHULKER_BOX) {
            return SkinPlan.Window.chest(3);
        }
        int rows = rows(type);
        return rows == 0 ? null : SkinPlan.Window.chest(rows);
    }

    private static int rows(MenuType<?> type) {
        if (type == MenuType.GENERIC_9x1) {
            return 1;
        }
        if (type == MenuType.GENERIC_9x2) {
            return 2;
        }
        if (type == MenuType.GENERIC_9x3) {
            return 3;
        }
        if (type == MenuType.GENERIC_9x4) {
            return 4;
        }
        if (type == MenuType.GENERIC_9x5) {
            return 5;
        }
        return type == MenuType.GENERIC_9x6 ? 6 : 0;
    }
}
