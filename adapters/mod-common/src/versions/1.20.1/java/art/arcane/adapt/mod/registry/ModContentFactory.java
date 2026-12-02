package art.arcane.adapt.mod.registry;

import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.registry.block.AdaptBlock;
import art.arcane.adapt.mod.registry.block.AdaptBlockEntity;
import art.arcane.adapt.mod.registry.block.AdaptDataBlock;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;

import java.util.ArrayList;
import java.util.List;

/** Builds the game objects behind declared content, in this version's constructors. */
public final class ModContentFactory {
    private static final Id SNOWBALL = Id.minecraft("snowball");
    private static final Id ARROW = Id.minecraft("arrow");

    private ModContentFactory() {
    }

    public static <T extends Entity> EntityType<T> entityType(Id id, EntityType.EntityFactory<T> factory, float width, float height,
                                                              int trackingRange, int updateInterval) {
        return EntityType.Builder.of(factory, MobCategory.MISC).sized(width, height).clientTrackingRange(trackingRange)
                .updateInterval(updateInterval).fireImmune().build(id.toString());
    }

    static AdaptBlock block(CustomBlock.Definition<?> definition) {
        BlockBehaviour.Properties properties = AdaptBlock.properties(definition);
        if (!definition.collides()) {
            properties.noCollission();
        }
        if (definition.temporary()) {
            properties.pushReaction(PushReaction.BLOCK);
        }
        return AdaptBlock.create(definition, properties);
    }

    /** A registered item; one that keeps its base's projectile or equipment use is that kind of item of its own. */
    static Item item(CustomItem.Definition<?> definition) {
        Id id = definition.id();
        Id base = definition.baseItem();
        boolean projectile = definition.projectile();
        int maxStackSize = definition.maxStackSize();
        Item.Properties properties = new Item.Properties();
        if (maxStackSize > 0) {
            properties.stacksTo(maxStackSize);
        }
        Item equipment = ModItemKinds.equipment(definition, properties);
        if (equipment != null) {
            return equipment;
        }
        if (projectile && SNOWBALL.equals(base)) {
            return new SnowballItem(properties);
        }
        if (projectile && ARROW.equals(base)) {
            return new ArrowItem(properties);
        }
        return new Item(properties);
    }

    static Item blockItem(Id id, Block block) {
        return new BlockItem(block, new Item.Properties());
    }

    static BlockEntityType<AdaptBlockEntity> blockEntityType(AdaptDataBlock block) {
        return BlockEntityType.Builder.<AdaptBlockEntity>of((BlockPos pos, BlockState state) -> new AdaptBlockEntity(block.blockEntityType(), pos, state), block)
                .build(null);
    }

    static Potion potion(Id id, List<EffectInstance> effects) {
        List<MobEffectInstance> instances = new ArrayList<>(effects.size());
        for (EffectInstance effect : effects) {
            Holder<MobEffect> type = ModConversions.effect(effect.type());
            if (type != null) {
                instances.add(new MobEffectInstance(type.value(), effect.durationTicks(), effect.amplifier(), effect.ambient(),
                        effect.particles(), effect.icon()));
            }
        }
        return new Potion(id.path().replace('/', '.'), instances.toArray(MobEffectInstance[]::new));
    }
}
