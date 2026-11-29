package art.arcane.adapt.mod.platform;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.mod.platform.item.ModItemRef;
import art.arcane.adapt.util.common.misc.CustomModelPort;
import art.arcane.adapt.util.common.misc.ItemLooks;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * On 26.x a look is custom model data float 0, never an item model, so a client with neither the mod nor the pack draws
 * the plain material. A unit test has no registry load to bind the stick's default components, so it binds them itself.
 */
class ItemLookStampTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        if (!Items.STICK.builtInRegistryHolder().areComponentsBound()) {
            Items.STICK.builtInRegistryHolder().bindComponents(DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64).build());
        }
    }

    @BeforeEach
    void installPort() {
        AdaptPorts.install(CustomModelPort.class, new ModCustomModelPort());
    }

    @AfterEach
    void removePort() {
        AdaptPorts.uninstall(CustomModelPort.class);
    }

    @Test
    void aLookStampsItsNumberAndNothingElse() {
        ItemStack stack = new ItemStack(Items.STICK);
        ItemLooks.apply(new ModItemRef(stack), "chalk-arc-bow");
        CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        assertEquals(List.of((float) ItemLooks.number("chalk-arc-bow")), data.floats());
        assertTrue(data.strings().isEmpty() && data.flags().isEmpty() && data.colors().isEmpty());
        assertEquals(1, stack.getComponentsPatch().size(), stack.getComponentsPatch().toString());
    }

    @Test
    void anUnknownLookLeavesTheStackPlain() {
        ItemStack stack = new ItemStack(Items.STICK);
        ItemLooks.apply(new ModItemRef(stack), "no-such-look");
        assertFalse(stack.has(DataComponents.CUSTOM_MODEL_DATA));
    }
}
