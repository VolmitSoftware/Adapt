package art.arcane.adapt.mod.registry.entity;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.mod.registry.ModContentFactory;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.world.entity.EntityType;

import java.util.List;
import java.util.function.BiConsumer;

/** The eight registered entity types, one per {@link EntityKind}. Built when a loader first registers entity types. */
public final class AdaptEntityTypes {
    public static final EntityType<AdaptEffectAnchor> EFFECT_ANCHOR = ModContentFactory.entityType(EntityKind.EFFECT_ANCHOR.id(),
            AdaptEffectAnchor::new, 0.25F, 0.25F, 10, 20);
    public static final EntityType<AdaptThrownItem> THROWN_ITEM = ModContentFactory.entityType(EntityKind.THROWN_ITEM.id(),
            AdaptThrownItem::new, 0.25F, 0.25F, 4, 2);
    public static final EntityType<AdaptThrownBlock> THROWN_BLOCK = ModContentFactory.entityType(EntityKind.THROWN_BLOCK.id(),
            AdaptThrownBlock::new, 0.98F, 0.98F, 10, 2);
    public static final EntityType<AdaptBolt> BOLT = ModContentFactory.entityType(EntityKind.BOLT.id(),
            AdaptBolt::new, 0.5F, 0.5F, 4, 1);
    public static final EntityType<AdaptHoldAnchor> HOLD_ANCHOR = ModContentFactory.entityType(EntityKind.HOLD_ANCHOR.id(),
            AdaptHoldAnchor::new, 0.1F, 0.1F, 10, 1);
    public static final EntityType<AdaptHook> HOOK = ModContentFactory.entityType(EntityKind.HOOK.id(),
            AdaptHook::new, 0.25F, 0.25F, 4, 2);
    public static final EntityType<AdaptDecoy> DECOY = ModContentFactory.entityType(EntityKind.DECOY.id(),
            AdaptDecoy::new, 0.6F, 1.8F, 10, 3);
    public static final EntityType<AdaptField> FIELD = ModContentFactory.entityType(EntityKind.FIELD.id(),
            AdaptField::new, 1.0F, 1.0F, 10, 20);

    private static final List<EntityType<? extends AdaptEntity>> ALL = List.of(EFFECT_ANCHOR, THROWN_ITEM, THROWN_BLOCK,
            BOLT, HOLD_ANCHOR, HOOK, DECOY, FIELD);

    private AdaptEntityTypes() {
    }

    public static EntityType<? extends AdaptEntity> of(EntityKind kind) {
        return switch (kind) {
            case EFFECT_ANCHOR -> EFFECT_ANCHOR;
            case THROWN_ITEM -> THROWN_ITEM;
            case THROWN_BLOCK -> THROWN_BLOCK;
            case BOLT -> BOLT;
            case HOLD_ANCHOR -> HOLD_ANCHOR;
            case HOOK -> HOOK;
            case DECOY -> DECOY;
            case FIELD -> FIELD;
        };
    }

    public static List<EntityType<? extends AdaptEntity>> all() {
        return ALL;
    }

    public static void register(BiConsumer<Id, EntityType<?>> sink) {
        for (EntityKind kind : EntityKind.values()) {
            sink.accept(kind.id(), of(kind));
        }
    }
}
