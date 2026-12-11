package art.arcane.adapt.mod.event;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.menu.ClickKind;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every click carries one entry per top slot, result slot included and the player's rows left out, as Paper's top
 * inventory reports them, so the take guards of cartography tables and looms see their inputs. Containers need a
 * bootstrapped registry, so this runs on Fabric only; a unit test cannot bind item components on every target, so the
 * slots stay empty and the count tells the slots apart.
 */
class ViewContentsTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void takingACartographyOutputCarriesBothInputsAndTheOutput() {
        SimpleContainer own = new SimpleContainer(36);
        SimpleContainer inputs = new SimpleContainer(2);
        ResultContainer result = new ResultContainer();
        InventoryClickEvent take = take(InventoryKind.CARTOGRAPHY, 2);

        InventoryHooks.viewContents(take, slots(own, new Slot(inputs, 0, 0, 0, Slot.Section.INPUT), new Slot(inputs, 1, 0, 0, Slot.Section.INPUT), new Slot(result, 0, 0, 0, Slot.Section.RESULT)),
            own);

        assertEquals(3, take.topItems().size());
        assertTrue(take.selectedTradeCost().isEmpty());
    }

    @Test
    void takingALoomOutputCarriesItsThreeInputsAndTheOutput() {
        SimpleContainer own = new SimpleContainer(36);
        SimpleContainer inputs = new SimpleContainer(3);
        InventoryClickEvent take = take(InventoryKind.LOOM, 3);

        InventoryHooks.viewContents(take, slots(own, new Slot(inputs, 0, 0, 0, Slot.Section.INPUT), new Slot(inputs, 1, 0, 0, Slot.Section.INPUT), new Slot(inputs, 2, 0, 0, Slot.Section.INPUT),
            new Slot(new ResultContainer(), 0, 0, 0, Slot.Section.RESULT)), own);

        assertEquals(4, take.topItems().size());
    }

    @Test
    void everyViewCarriesItsTopSlotsAndNoneOfThePlayersRows() {
        for (InventoryKind view : InventoryKind.values()) {
            SimpleContainer own = new SimpleContainer(36);
            SimpleContainer top = new SimpleContainer(2);
            InventoryClickEvent click = take(view, 0);

            InventoryHooks.viewContents(click, slots(own, new Slot(top, 0, 0, 0, Slot.Section.CONTAINER), new Slot(top, 1, 0, 0, Slot.Section.CONTAINER)), own);

            assertEquals(2, click.topItems().size(), view.name());
        }
    }

    /** The top slots followed by the 36 slots of the player's own inventory, as every vanilla menu lays them out. */
    private static List<Slot> slots(SimpleContainer own, Slot... top) {
        List<Slot> slots = new ArrayList<>(List.of(top));
        for (int index = 0; index < own.getContainerSize(); index++) {
            slots.add(new Slot(own, index, 0, 0, Slot.Section.INVENTORY));
        }
        return slots;
    }

    private static InventoryClickEvent take(InventoryKind view, int rawSlot) {
        return new InventoryClickEvent(player(), view, view, rawSlot, rawSlot, SlotKind.RESULT, ClickKind.LEFT,
            InventoryAction.PICKUP_ALL, -1, null, null);
    }

    private static PlayerRef player() {
        return (PlayerRef) Proxy.newProxyInstance(PlayerRef.class.getClassLoader(), new Class<?>[]{PlayerRef.class},
            (Object proxy, Method method, Object[] arguments) -> {
                throw new UnsupportedOperationException(method.getName());
            });
    }
}
