package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.EnchantLevelPort;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Level hooks on the game's enchantment level read of a stack. */
public final class ModEnchantLevelPort implements EnchantLevelPort {
    private static final List<LevelHook> HOOKS = new CopyOnWriteArrayList<>();

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public Subscription onLevel(LevelHook hook) {
        if (hook == null) {
            return Subscription.NONE;
        }
        HOOKS.add(hook);
        return () -> HOOKS.remove(hook);
    }

    public static boolean idle() {
        return HOOKS.isEmpty();
    }

    /** The level after every hook; called from the enchantment level read. */
    public static int level(ItemStack stack, Id enchantment, int level) {
        if (stack == null || stack.isEmpty() || enchantment == null) {
            return level;
        }
        ItemRef item = ModRefs.item(stack);
        int changed = level;
        for (LevelHook hook : HOOKS) {
            changed = hook.level(item, enchantment, changed);
        }
        return Math.max(0, changed);
    }
}
