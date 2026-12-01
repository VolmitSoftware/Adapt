package art.arcane.adapt.client.items.jei;

import art.arcane.adapt.client.items.ItemIndex;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.ISubtypeRegistration;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

final class JeiSubtypeAccess {
    private static final ISubtypeInterpreter<ItemStack> IDENTITY = new ISubtypeInterpreter<>() {
        @Override
        public Object getSubtypeData(ItemStack stack, UidContext context) {
            return ItemIndex.identityKey(stack);
        }

        @Override
        public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
            Object key = ItemIndex.identityKey(stack);
            return key == null ? "" : Integer.toHexString(key.hashCode());
        }
    };

    private JeiSubtypeAccess() {}

    static void register(ISubtypeRegistration registry, Item item) {
        registry.registerSubtypeInterpreter(item, IDENTITY);
    }

    static Object uid(IIngredientHelper<ItemStack> helper, ItemStack stack, UidContext context) {
        return helper.getUid(stack, context);
    }
}
