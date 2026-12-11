package art.arcane.adapt.mod.event;

import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The crafter (1.21.1 and later) puts its output after the player rows at raw slot 45, where Paper reports RESULT.
 * Its view is OTHER on both platforms, since InventoryKind has no crafter. A ResultContainer needs a bootstrapped
 * registry, so this runs on Fabric only.
 */
class CrafterOutputSlotTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theCrafterOutputAfterThePlayerRowsIsTheResult() {
        Slot output = new Slot(new ResultContainer(), 0, 134, 35, Slot.Section.RESULT);
        output.index = 45;
        assertEquals(SlotKind.RESULT, ModEventMaps.slotKind(InventoryKind.OTHER, output));
    }
}
