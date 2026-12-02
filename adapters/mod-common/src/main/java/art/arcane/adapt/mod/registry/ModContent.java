package art.arcane.adapt.mod.registry;

import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.CustomPotion;
import art.arcane.adapt.api.declare.DeclarationSet;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.mod.registry.block.AdaptBlock;
import art.arcane.adapt.mod.registry.block.AdaptBlockEntity;
import art.arcane.adapt.mod.registry.block.AdaptDataBlock;
import art.arcane.adapt.mod.registry.effect.AdaptMobEffect;
import art.arcane.adapt.mod.registry.entity.AdaptEntityTypes;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The game objects behind the declaration set, built once, by kind, as each loader's registry phase asks for them.
 * Blocks come before items and block entity types, effects before potions; each call registers its kind through the
 * sink it is given.
 */
public final class ModContent {
    /** The id of the creative tab. */
    public static final Id TAB = Id.adapt("adapt");

    private static final Map<Id, AdaptBlock> BLOCKS = new LinkedHashMap<>();
    private static final Map<Id, Item> ITEMS = new LinkedHashMap<>();
    private static final Map<Id, BlockEntityType<AdaptBlockEntity>> BLOCK_ENTITIES = new LinkedHashMap<>();
    private static final Map<Id, MobEffect> EFFECTS = new LinkedHashMap<>();
    private static final Map<Id, Potion> POTIONS = new LinkedHashMap<>();
    private static CreativeModeTab tab;

    private ModContent() {
    }

    public static synchronized void blocks(BiConsumer<Id, Block> sink) {
        for (AdaptBlock block : buildBlocks().values()) {
            sink.accept(block.definition().id(), block);
        }
    }

    /** Declared items and the items of declared blocks that have one. */
    public static synchronized void items(BiConsumer<Id, Item> sink) {
        DeclarationSet set = ModRegistries.declare();
        if (ITEMS.isEmpty()) {
            for (CustomItem.Definition<?> item : set.items().values()) {
                ITEMS.put(item.id(), ModContentFactory.item(item.id(), item.maxStackSize(), item.baseItem(), item.projectile()));
            }
            for (AdaptBlock block : buildBlocks().values()) {
                Id id = block.definition().id();
                if (block.definition().hasItem() && !ITEMS.containsKey(id)) {
                    ITEMS.put(id, ModContentFactory.blockItem(id, block));
                }
            }
        }
        ITEMS.forEach(sink);
    }

    public static synchronized void blockEntities(BiConsumer<Id, BlockEntityType<?>> sink) {
        if (BLOCK_ENTITIES.isEmpty()) {
            for (AdaptBlock block : buildBlocks().values()) {
                if (block instanceof AdaptDataBlock data) {
                    BlockEntityType<AdaptBlockEntity> type = ModContentFactory.blockEntityType(data);
                    data.blockEntityType(type);
                    BLOCK_ENTITIES.put(block.definition().id(), type);
                }
            }
        }
        BLOCK_ENTITIES.forEach(sink);
    }

    public static synchronized void entities(BiConsumer<Id, EntityType<?>> sink) {
        AdaptEntityTypes.register(sink);
    }

    public static synchronized void effects(BiConsumer<Id, MobEffect> sink) {
        if (EFFECTS.isEmpty()) {
            for (CustomEffect.Definition effect : ModRegistries.declare().effects().values()) {
                EFFECTS.put(effect.id(), new AdaptMobEffect(effect));
            }
        }
        EFFECTS.forEach(sink);
    }

    /** Potions resolve their effects by id, so effects must be registered first. */
    public static synchronized void potions(BiConsumer<Id, Potion> sink) {
        if (POTIONS.isEmpty()) {
            for (CustomPotion.Definition potion : ModRegistries.declare().potions().values()) {
                POTIONS.put(potion.id(), ModContentFactory.potion(potion.id(), potion.effects()));
            }
        }
        POTIONS.forEach(sink);
    }

    /**
     * The one creative tab. Its contents come from each loader's tab contents event, which lists {@link #items()}: the
     * vanilla display generator takes a type this version does not expose.
     */
    public static synchronized void tab(BiConsumer<Id, CreativeModeTab> sink) {
        sink.accept(TAB, creativeTab());
        ModRegistries.markRegistered();
    }

    public static synchronized CreativeModeTab creativeTab() {
        if (tab == null) {
            tab = CreativeModeTab.builder(CreativeModeTab.Row.TOP, 0).title(Component.translatable("itemGroup.adapt")).icon(ModContent::icon).build();
        }
        return tab;
    }

    public static synchronized Map<Id, Item> items() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(ITEMS));
    }

    public static synchronized AdaptBlock block(Id id) {
        return BLOCKS.get(id);
    }

    public static synchronized Item item(Id id) {
        return ITEMS.get(id);
    }

    public static synchronized MobEffect effect(Id id) {
        return EFFECTS.get(id);
    }

    private static ItemStack icon() {
        Map<Id, Item> registered = items();
        return registered.isEmpty() ? new ItemStack(Items.EXPERIENCE_BOTTLE) : new ItemStack(registered.values().iterator().next());
    }

    private static Map<Id, AdaptBlock> buildBlocks() {
        if (BLOCKS.isEmpty()) {
            for (CustomBlock.Definition<?> block : ModRegistries.declare().blocks().values()) {
                BLOCKS.put(block.id(), ModContentFactory.block(block));
            }
        }
        return BLOCKS;
    }
}
