package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.ItemComponentPort;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.item.ItemRef;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * A crossbow's charged projectiles in its tag, as vanilla keeps them on this version. There is no blocks_attacks
 * component here, so stamping one is refused.
 */
public final class ModItemComponentPort implements ItemComponentPort {
    private static final String CHARGED_PROJECTILES = "ChargedProjectiles";

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean blocksAttacks(ItemRef item, BlocksAttacksSpec spec) {
        return false;
    }

    @Override
    public List<ItemRef> chargedProjectiles(ItemRef crossbow) {
        ItemStack stack = crossbow == null ? ItemStack.EMPTY : ModRefs.item(crossbow);
        CompoundTag tag = stack.is(Items.CROSSBOW) ? stack.getTag() : null;
        if (tag == null || !tag.contains(CHARGED_PROJECTILES, Tag.TAG_LIST)) {
            return List.of();
        }
        ListTag saved = tag.getList(CHARGED_PROJECTILES, Tag.TAG_COMPOUND);
        List<ItemRef> out = new ArrayList<>(saved.size());
        for (int index = 0; index < saved.size(); index++) {
            ItemStack projectile = ItemStack.of(saved.getCompound(index));
            if (!projectile.isEmpty()) {
                out.add(ModRefs.item(projectile));
            }
        }
        return out;
    }

    @Override
    public boolean setChargedProjectiles(ItemRef crossbow, List<ItemRef> projectiles) {
        ItemStack stack = crossbow == null ? ItemStack.EMPTY : ModRefs.item(crossbow);
        if (!stack.is(Items.CROSSBOW) || projectiles == null) {
            return false;
        }
        ListTag saved = new ListTag();
        for (ItemRef projectile : projectiles) {
            if (projectile != null && !projectile.isEmpty()) {
                saved.add(ModRefs.item(projectile).save(new CompoundTag()));
            }
        }
        stack.getOrCreateTag().put(CHARGED_PROJECTILES, saved);
        CrossbowItem.setCharged(stack, !saved.isEmpty());
        return true;
    }
}
