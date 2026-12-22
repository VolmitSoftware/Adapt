package art.arcane.adapt.mod.event.entity;

import art.arcane.adapt.mod.event.ModEvents;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.entity.EntityLoadCrossbowEvent;
import art.arcane.adapt.platform.event.entity.EntityResurrectEvent;
import art.arcane.adapt.platform.event.entity.EntitySpellCastEvent;
import art.arcane.adapt.platform.event.entity.EntityTeleportEvent;
import art.arcane.adapt.platform.event.entity.EntityWorldEvent;
import art.arcane.adapt.platform.event.entity.ItemDespawnEvent;
import art.arcane.adapt.platform.event.entity.ItemMergeEvent;
import art.arcane.adapt.platform.event.entity.WardenAngerChangeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Entities entering and leaving a level's tracking, item entities that despawn or merge, and the
 * teleports, totems, spells, warden anger and crossbow loads of living entities.
 */
public final class EntityLifeHooks {
    private EntityLifeHooks() {
    }

    public static void tracking(Entity entity, EntityWorldEvent.Phase phase) {
        if (ModEvents.listening(EntityWorldEvent.class)) {
            ModEvents.post(new EntityWorldEvent(ModRefs.entity(entity), phase));
        }
    }

    /** True when a handler cancelled; the caller then keeps the item and restarts its age. */
    public static boolean despawning(ItemEntity item) {
        if (item.getItem().isEmpty() || !(item.level() instanceof ServerLevel level) || !ModEvents.listening(ItemDespawnEvent.class)) {
            return false;
        }
        return ModEvents.post(new ItemDespawnEvent((ItemEntityRef) ModRefs.entity(item),
            ModRefs.loc(level, item.position(), item.getYRot(), item.getXRot()))).isCancelled();
    }

    /** {@code from} is the stack that would be merged away into {@code into}. True when a handler cancelled. */
    public static boolean merging(ItemEntity into, ItemEntity from) {
        if (!(into.level() instanceof ServerLevel) || !ModEvents.listening(ItemMergeEvent.class)) {
            return false;
        }
        return ModEvents.post(new ItemMergeEvent((ItemEntityRef) ModRefs.entity(from), (ItemEntityRef) ModRefs.entity(into))).isCancelled();
    }

    /**
     * A non-player entity teleporting itself (endermen, chorus fruit, foxes). Returns the destination to use,
     * or null when a handler cancelled.
     */
    public static @Nullable Vec3 teleporting(LivingEntity entity, Vec3 destination) {
        if (entity instanceof ServerPlayer || !(entity.level() instanceof ServerLevel level)
            || !ModEvents.listening(EntityTeleportEvent.class)) {
            return destination;
        }
        Loc to = ModRefs.loc(level, destination, entity.getYRot(), entity.getXRot());
        EntityTeleportEvent event = ModEvents.post(new EntityTeleportEvent(ModRefs.entity(entity),
            ModRefs.loc(level, entity.position(), entity.getYRot(), entity.getXRot()), to));
        if (event.isCancelled()) {
            return null;
        }
        return event.to().equals(to) ? destination : new Vec3(event.to().x(), event.to().y(), event.to().z());
    }

    /** A dying entity holding a totem of undying. True when a handler cancelled and the totem is not used. */
    public static boolean resurrecting(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel) || !ModEvents.listening(EntityResurrectEvent.class)) {
            return false;
        }
        Hand hand = totemHand(entity);
        return hand != null && ModEvents.post(new EntityResurrectEvent(ModRefs.living(entity), hand)).isCancelled();
    }

    private static @Nullable Hand totemHand(LivingEntity entity) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (entity.getItemInHand(hand).is(Items.TOTEM_OF_UNDYING)) {
                return ModConversions.hand(hand);
            }
        }
        return null;
    }

    /** An illager about to cast {@code spell}. True when a handler cancelled. */
    public static boolean spellCasting(Mob caster, Id spell) {
        if (!(caster.level() instanceof ServerLevel) || !ModEvents.listening(EntitySpellCastEvent.class)) {
            return false;
        }
        return ModEvents.post(new EntitySpellCastEvent(ModRefs.living(caster), spell)).isCancelled();
    }

    /**
     * A warden's anger at {@code target} about to go from {@code oldAnger} to {@code newAnger}. Returns the
     * anger to set, or -1 when a handler cancelled.
     */
    public static int wardenAnger(Mob warden, @Nullable Entity target, int oldAnger, int newAnger) {
        if (!(warden.level() instanceof ServerLevel) || !ModEvents.listening(WardenAngerChangeEvent.class)) {
            return newAnger;
        }
        WardenAngerChangeEvent event = ModEvents.post(new WardenAngerChangeEvent(ModRefs.mob(warden),
            target == null ? null : ModRefs.entity(target), oldAnger, newAnger));
        return event.isCancelled() ? -1 : event.newAnger();
    }

    /** A crossbow about to load. Null when nobody listens; the caller applies cancel and a set projectile. */
    public static @Nullable EntityLoadCrossbowEvent crossbowLoading(LivingEntity entity, ItemStack crossbow) {
        if (!(entity.level() instanceof ServerLevel) || !ModEvents.listening(EntityLoadCrossbowEvent.class)) {
            return null;
        }
        InteractionHand hand = entity.getOffhandItem() == crossbow ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        return ModEvents.post(new EntityLoadCrossbowEvent(ModRefs.living(entity), ModRefs.item(crossbow),
            ModConversions.hand(hand)));
    }
}
