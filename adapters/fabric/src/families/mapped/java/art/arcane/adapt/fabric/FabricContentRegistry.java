package art.arcane.adapt.fabric;

import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.registry.ModContent;
import art.arcane.adapt.platform.value.Id;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroupEntries;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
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

/** Registers the declaration set with Fabric: items, blocks, block entities, entity types, effects, potions and the creative tab; components are custom data tags here. */
public final class FabricContentRegistry {
    private FabricContentRegistry() {
    }

    public static void register() {
        ModContent.blocks((Id id, Block block) -> Registry.register(BuiltInRegistries.BLOCK, ModConversions.identifier(id), block));
        ModContent.items((Id id, Item item) -> Registry.register(BuiltInRegistries.ITEM, ModConversions.identifier(id), item));
        ModContent.blockEntities((Id id, BlockEntityType<?> type) -> Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, ModConversions.identifier(id), type));
        ModContent.entities((Id id, EntityType<?> type) -> Registry.register(BuiltInRegistries.ENTITY_TYPE, ModConversions.identifier(id), type));
        ModContent.effects((Id id, MobEffect effect) -> Registry.register(BuiltInRegistries.MOB_EFFECT, ModConversions.identifier(id), effect));
        ModContent.potions((Id id, Potion potion) -> Registry.register(BuiltInRegistries.POTION, ModConversions.identifier(id), potion));
        ModContent.tab((Id id, CreativeModeTab tab) -> Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, ModConversions.identifier(id), tab));
        ItemGroupEvents.modifyEntriesEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, ModConversions.identifier(ModContent.TAB)))
                .register((FabricItemGroupEntries entries) -> {
                    for (Item item : ModContent.items().values()) {
                        entries.accept(new ItemStack(item));
                    }
                });
    }
}
