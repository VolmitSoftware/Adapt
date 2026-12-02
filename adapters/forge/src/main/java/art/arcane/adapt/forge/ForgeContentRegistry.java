package art.arcane.adapt.forge;

import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.registry.ModComponents;
import art.arcane.adapt.mod.registry.ModContent;
import art.arcane.adapt.mod.registry.ModRegistries;
import art.arcane.adapt.mod.registry.SpriteOptions;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.registries.RegisterEvent;

/** Registers the declaration set with Forge: blocks, items, block entities, entity types, effects, potions, components and the creative tab. */
public final class ForgeContentRegistry {
    private ForgeContentRegistry() {
    }

    public static void register(BusGroup modBusGroup) {
        RegisterEvent.getBus(modBusGroup).addListener(ForgeContentRegistry::onRegister);
        BuildCreativeModeTabContentsEvent.BUS.addListener(ForgeContentRegistry::onTabContents);
    }

    private static void onTabContents(BuildCreativeModeTabContentsEvent event) {
        if (event.getTab() == ModContent.creativeTab()) {
            for (Item item : ModContent.items().values()) {
                event.accept(new ItemStack(item));
            }
        }
    }

    private static void onRegister(RegisterEvent event) {
        ResourceKey<? extends Registry<?>> key = event.getRegistryKey();
        if (key.equals(Registries.DATA_COMPONENT_TYPE)) {
            ModComponents.register(ModRegistries.declare().components().values(), (Id id, DataComponentType<?> type) ->
                    event.register(Registries.DATA_COMPONENT_TYPE, ModConversions.identifier(id), () -> type));
        } else if (key.equals(Registries.BLOCK)) {
            ModContent.blocks((Id id, Block block) -> event.register(Registries.BLOCK, ModConversions.identifier(id), () -> block));
        } else if (key.equals(Registries.ITEM)) {
            ModContent.items((Id id, Item item) -> event.register(Registries.ITEM, ModConversions.identifier(id), () -> item));
        } else if (key.equals(Registries.BLOCK_ENTITY_TYPE)) {
            ModContent.blockEntities((Id id, BlockEntityType<?> type) -> event.register(Registries.BLOCK_ENTITY_TYPE, ModConversions.identifier(id), () -> type));
        } else if (key.equals(Registries.ENTITY_TYPE)) {
            ModContent.entities((Id id, EntityType<?> type) -> event.register(Registries.ENTITY_TYPE, ModConversions.identifier(id), () -> type));
        } else if (key.equals(Registries.MOB_EFFECT)) {
            ModContent.effects((Id id, MobEffect effect) -> event.register(Registries.MOB_EFFECT, ModConversions.identifier(id), () -> effect));
        } else if (key.equals(Registries.POTION)) {
            ModContent.potions((Id id, Potion potion) -> event.register(Registries.POTION, ModConversions.identifier(id), () -> potion));
        } else if (key.equals(Registries.PARTICLE_TYPE)) {
            event.register(Registries.PARTICLE_TYPE, ModConversions.identifier(SpriteOptions.ID), () -> SpriteOptions.TYPE);
        } else if (key.equals(Registries.CREATIVE_MODE_TAB)) {
            ModContent.tab((Id id, CreativeModeTab tab) -> event.register(Registries.CREATIVE_MODE_TAB, ModConversions.identifier(id), () -> tab));
        }
    }
}
