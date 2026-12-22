package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.ItemComponentPort;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.item.ItemRef;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;

import java.util.ArrayList;
import java.util.List;

/** The charged_projectiles item component. This version has no blocks_attacks component, so stamping one is refused. */
public final class ModItemComponentPort implements ItemComponentPort {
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
        if (!stack.is(Items.CROSSBOW)) {
            return List.of();
        }
        ChargedProjectiles charged = stack.get(DataComponents.CHARGED_PROJECTILES);
        if (charged == null) {
            return List.of();
        }
        List<ItemRef> out = new ArrayList<>();
        for (ItemStack projectile : charged.getItems()) {
            out.add(ModRefs.item(projectile));
        }
        return out;
    }

    @Override
    public boolean setChargedProjectiles(ItemRef crossbow, List<ItemRef> projectiles) {
        ItemStack stack = crossbow == null ? ItemStack.EMPTY : ModRefs.item(crossbow);
        if (!stack.is(Items.CROSSBOW) || projectiles == null) {
            return false;
        }
        List<ItemStack> load = new ArrayList<>(projectiles.size());
        for (ItemRef projectile : projectiles) {
            if (projectile != null && !projectile.isEmpty()) {
                load.add(ModRefs.item(projectile).copy());
            }
        }
        stack.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(load));
        return true;
    }
}
