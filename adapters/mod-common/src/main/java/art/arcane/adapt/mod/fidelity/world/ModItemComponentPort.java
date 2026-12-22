package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.ItemComponentPort;
import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.item.ItemRef;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.component.ChargedProjectiles;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The blocks_attacks and charged_projectiles item components. */
public final class ModItemComponentPort implements ItemComponentPort {
    @Override
    public boolean available() {
        return true;
    }

    /**
     * One damage reduction with no flat part, as {@link BlocksAttacksSpec} has none. Bypasses and sounds stay the stack's
     * own when it already blocks, and are the shield's otherwise.
     */
    @Override
    public boolean blocksAttacks(ItemRef item, BlocksAttacksSpec spec) {
        if (item == null || item.isEmpty()) {
            return false;
        }
        ItemStack stack = ModRefs.item(item);
        if (spec == null) {
            BlocksAttacks prototype = stack.getPrototype().get(DataComponents.BLOCKS_ATTACKS);
            if (prototype == null) {
                stack.remove(DataComponents.BLOCKS_ATTACKS);
            } else {
                stack.set(DataComponents.BLOCKS_ATTACKS, prototype);
            }
            return true;
        }
        BlocksAttacks current = stack.get(DataComponents.BLOCKS_ATTACKS);
        BlocksAttacks.DamageReduction reduction = new BlocksAttacks.DamageReduction(spec.horizontalAngle(), Optional.empty(),
            0.0F, spec.damageFactor());
        BlocksAttacks stamped = current == null
            ? new BlocksAttacks(spec.blockDelaySeconds(), spec.disableCooldownScale(), List.of(reduction),
                BlocksAttacks.ItemDamageFunction.DEFAULT, shieldBypass(), Optional.of(SoundEvents.SHIELD_BLOCK),
                Optional.of(SoundEvents.SHIELD_BREAK))
            : new BlocksAttacks(spec.blockDelaySeconds(), spec.disableCooldownScale(), List.of(reduction), current.itemDamage(),
                current.bypassedBy(), current.blockSound(), current.disableSound());
        stack.set(DataComponents.BLOCKS_ATTACKS, stamped);
        return true;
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
        List<ItemRef> out = new ArrayList<>(charged.items().size());
        for (ItemStackTemplate template : charged.items()) {
            out.add(ModRefs.item(template.create()));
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
        stack.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.ofNonEmpty(load));
        return true;
    }

    private static Optional<HolderSet<DamageType>> shieldBypass() {
        MinecraftServer server = ModPlatform.server();
        if (server == null) {
            return Optional.empty();
        }
        return server.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).get(DamageTypeTags.BYPASSES_SHIELD)
            .map((HolderSet.Named<DamageType> tag) -> tag);
    }
}
