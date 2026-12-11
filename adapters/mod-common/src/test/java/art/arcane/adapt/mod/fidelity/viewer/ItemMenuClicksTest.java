package art.arcane.adapt.mod.fidelity.viewer;

import art.arcane.adapt.mod.event.InventoryHooks;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * A registered item menu moves real items, so its clicks are ordinary container clicks: the click hook must not take it
 * for one of Adapt's button menus, whose every click is refused.
 */
class ItemMenuClicksTest {
    /** NeoForge's game classes refuse to load without its loader, which a unit test does not have; the test is skipped there. */
    @BeforeAll
    static void bootstrap() {
        boolean booted;
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            booted = true;
        } catch (ExceptionInInitializerError e) {
            booted = false;
        }
        assumeTrue(booted, "Minecraft does not boot outside its loader on this platform");
    }

    @Test
    void anItemMenuIsNotAButtonMenu() {
        ModMenuPort.ItemMenu menu = new ModMenuPort.ItemMenu(MenuType.GENERIC_9x1, 1, new Inventory(null, new EntityEquipment()),
            new SimpleContainer(9), 1, (ItemStack stack) -> true, () -> true, (List<ItemStack> closed) -> {
            });

        assertFalse(InventoryHooks.adaptMenu(menu));
    }
}
