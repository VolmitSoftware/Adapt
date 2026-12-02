package art.arcane.adapt.mod.mixin.fidelity;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The vanilla mix table's private registration on this version. */
@Mixin(PotionBrewing.class)
public interface PotionBrewingAccess {
    @Invoker("addMix")
    static void adapt$addMix(Potion input, Item ingredient, Potion output) {
        throw new AssertionError();
    }
}
