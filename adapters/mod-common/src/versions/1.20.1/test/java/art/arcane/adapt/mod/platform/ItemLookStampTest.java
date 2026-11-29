package art.arcane.adapt.mod.platform;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.mod.platform.item.ModItemRef;
import art.arcane.adapt.util.common.misc.CustomModelPort;
import art.arcane.adapt.util.common.misc.ItemLooks;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** On 1.20.1 a look is the CustomModelData integer tag. */
class ItemLookStampTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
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
        assertEquals(ItemLooks.number("chalk-arc-bow"), stack.getTag().getInt("CustomModelData"));
        assertEquals(1, stack.getTag().size());
    }

    @Test
    void anUnknownLookLeavesTheStackPlain() {
        ItemStack stack = new ItemStack(Items.STICK);
        ItemLooks.apply(new ModItemRef(stack), "no-such-look");
        assertFalse(stack.hasTag());
    }
}
