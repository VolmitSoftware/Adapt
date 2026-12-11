package art.arcane.adapt.mod.fidelity.viewer;

import art.arcane.adapt.api.declare.CustomMenu;
import art.arcane.adapt.api.viewer.MenuPort;
import art.arcane.adapt.mod.fidelity.FidelityCompat;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.platform.ModText;
import art.arcane.adapt.mod.registry.ModRegistries;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Declared menus as vanilla generic chest menus of the menu's row count: the client draws its own chest screen, the
 * server filters what each slot takes. Slots opened on an item are stored on that item.
 */
public final class ModMenuPort implements MenuPort {
    static final DataKey<String> HOLDER_KEY = DataKey.of(Id.adapt("menu_holder"), DataCodecs.STRING);

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean openItem(PlayerRef player, Id menu, Hand hand, String title) {
        ServerPlayer handle = player == null ? null : ModRefs.player(player);
        CustomMenu declared = declared(menu);
        if (handle == null || declared == null || hand == null) {
            return false;
        }
        InteractionHand side = ModConversions.hand(hand);
        ItemStack holder = handle.getItemInHand(side);
        if (holder.isEmpty() || holder.getCount() != 1) {
            return false;
        }
        ModRefs.item(holder).data().set(HOLDER_KEY, declared.id().toString());
        NonNullList<ItemStack> slots = NonNullList.withSize(declared.rows() * 9, ItemStack.EMPTY);
        FidelityCompat.readMenuSlots(holder, slots);
        BooleanSupplier valid = () -> handle.getItemInHand(side) == holder && !holder.isEmpty();
        return show(handle, declared, title, slots, valid,
            (List<ItemStack> closed) -> FidelityCompat.writeMenuSlots(holder, closed));
    }

    @Override
    public boolean open(PlayerRef player, Id menu, String title, List<ItemRef> contents,
                        Consumer<List<ItemRef>> onClose) {
        ServerPlayer handle = player == null ? null : ModRefs.player(player);
        CustomMenu declared = declared(menu);
        if (handle == null || declared == null) {
            return false;
        }
        NonNullList<ItemStack> slots = NonNullList.withSize(declared.rows() * 9, ItemStack.EMPTY);
        if (contents != null) {
            for (int index = 0; index < Math.min(contents.size(), slots.size()); index++) {
                ItemRef item = contents.get(index);
                slots.set(index, item == null ? ItemStack.EMPTY : ModRefs.item(item).copy());
            }
        }
        return show(handle, declared, title, slots, () -> true, (List<ItemStack> closed) -> {
            if (onClose == null) {
                return;
            }
            List<ItemRef> out = new ArrayList<>(closed.size());
            for (ItemStack stack : closed) {
                out.add(ModRefs.item(stack));
            }
            onClose.accept(out);
        });
    }

    private static CustomMenu declared(Id menu) {
        return menu == null ? null : ModRegistries.declare().menus().get(menu);
    }

    private static boolean show(ServerPlayer player, CustomMenu menu, String title, NonNullList<ItemStack> slots,
                                BooleanSupplier valid, Consumer<List<ItemStack>> onClose) {
        SimpleContainer container = new SimpleContainer(slots.size());
        for (int index = 0; index < slots.size(); index++) {
            container.setItem(index, slots.get(index));
        }
        Predicate<ItemStack> accepts = accepts(menu);
        Component name = ModText.component(title == null ? "" : title);
        player.openMenu(new SimpleMenuProvider((int id, Inventory inventory, Player opener) ->
            new ItemMenu(type(menu.rows()), id, inventory, container, menu.rows(), accepts, valid, onClose), name));
        return player.containerMenu instanceof ItemMenu;
    }

    /** What a slot takes: never another holder of this menu, and only what the declaration accepts. */
    private static Predicate<ItemStack> accepts(CustomMenu menu) {
        String id = menu.id().toString();
        Predicate<ItemRef> declared = menu.accepts();
        return (ItemStack stack) -> {
            ItemRef item = ModRefs.item(stack);
            if (id.equals(item.data().get(HOLDER_KEY))) {
                return false;
            }
            return declared == null || declared.test(item);
        };
    }

    private static MenuType<ChestMenu> type(int rows) {
        return switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
    }

    /** A chest menu whose top slots take only accepted items and which hands its slots back once on close. */
    static final class ItemMenu extends ChestMenu {
        private final SimpleContainer container;
        private final BooleanSupplier valid;
        private final Consumer<List<ItemStack>> onClose;
        private boolean closed;

        ItemMenu(MenuType<ChestMenu> type, int id, Inventory inventory, SimpleContainer container, int rows,
                 Predicate<ItemStack> accepts, BooleanSupplier valid, Consumer<List<ItemStack>> onClose) {
            super(type, id, inventory, container, rows);
            this.container = container;
            this.valid = valid;
            this.onClose = onClose;
            for (int index = 0; index < rows * 9; index++) {
                Slot old = slots.get(index);
                Slot filtered = new Slot(container, old.getContainerSlot(), old.x, old.y, old.getSection()) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return accepts.test(stack);
                    }
                };
                filtered.index = old.index;
                slots.set(index, filtered);
            }
        }

        @Override
        public boolean stillValid(Player player) {
            return valid.getAsBoolean();
        }

        @Override
        public void removed(Player player) {
            super.removed(player);
            if (closed) {
                return;
            }
            closed = true;
            List<ItemStack> out = new ArrayList<>(container.getContainerSize());
            for (int index = 0; index < container.getContainerSize(); index++) {
                out.add(container.getItem(index).copy());
            }
            onClose.accept(out);
        }
    }
}
