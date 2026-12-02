package art.arcane.adapt.mod.fidelity.mob;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.fidelity.FidelityCompat;
import art.arcane.adapt.mod.fidelity.state.ClientStates;
import art.arcane.adapt.mod.fidelity.world.WorldUiViewers;
import art.arcane.adapt.mod.platform.Compat;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.ItemRef;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.polarbear.PolarBear;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Accents from each mob's own vanilla animations: arm swings, entity events, short pose changes reverted a few ticks
 * later. A kind without the animation reports false.
 */
public final class ModAccentPort implements AccentPort {
    static final byte ATTACK_EVENT = 4;
    static final byte SHAKE_EVENT = 8;
    static final int OFFER_TICKS = 40;
    static final int POSE_TICKS = 10;
    static final int ARMS_TICKS = 20;
    static final int EAT_TICKS = 16;

    private final boolean enabled;
    private final List<Revert> reverts = new ArrayList<>();
    private long tick;

    private record Revert(long at, Runnable action) {
    }

    public ModAccentPort() {
        this.enabled = AccentSettings.enabled();
        ModHosts.onServerTick(this::tick);
        ModHosts.onServerStopping((MinecraftServer server) -> reverts.clear());
    }

    @Override
    public boolean available() {
        return enabled;
    }

    @Override
    public boolean play(EntityRef entity, Accent accent) {
        Entity handle = !enabled || entity == null || accent == null ? null : ModRefs.entity(entity);
        if (handle == null || handle.isRemoved() || handle.level().isClientSide()) {
            return false;
        }
        return switch (accent) {
            case SWING -> swing(handle, InteractionHand.MAIN_HAND);
            case SWING_OFFHAND -> swing(handle, InteractionHand.OFF_HAND);
            case ARMS_RAISED -> armsRaised(handle);
            case OFFER -> offer(handle);
            case REAR -> rear(handle);
            case CROUCH -> crouch(handle);
            case SHAKE -> shake(handle);
            case HURT -> hurt(handle);
            case BLOCK -> block(handle);
        };
    }

    @Override
    public boolean eat(EntityRef entity, ItemRef food) {
        Entity handle = !enabled || entity == null || food == null || food.isEmpty() ? null : ModRefs.entity(entity);
        if (!(handle instanceof Mob mob) || mob.isRemoved() || mob.level().isClientSide() || mob.isUsingItem()) {
            return false;
        }
        ItemStack bite = ModRefs.item(food).copyWithCount(1);
        if (bite.isEmpty()) {
            return false;
        }
        ItemStack held = mob.getItemInHand(InteractionHand.MAIN_HAND);
        mob.setItemInHand(InteractionHand.MAIN_HAND, bite);
        mob.startUsingItem(InteractionHand.MAIN_HAND);
        later(EAT_TICKS, () -> {
            if (mob.isUsingItem()) {
                mob.stopUsingItem();
            }
            if (mob.getItemInHand(InteractionHand.MAIN_HAND) == bite) {
                mob.setItemInHand(InteractionHand.MAIN_HAND, held);
            }
        });
        return true;
    }

    @Override
    public boolean swingSpeed(EntityRef entity, double factor, int ticks) {
        Entity handle = !enabled || entity == null || !Double.isFinite(factor) || factor <= 0.0D ? null
            : ModRefs.entity(entity);
        if (!(handle instanceof LivingEntity living) || living.isRemoved() || living.level().isClientSide()) {
            return false;
        }
        FxFrame frame = new FxFrame.ClientState(ClientStates.ENTITY_SWING, FxArgs.builder()
            .integer(ClientStates.ENTITY, living.getId()).number(ClientStates.FACTOR, factor)
            .number(ClientStates.TICKS, ticks).build());
        WorldUiViewers.send(entity.location(), WorldUiViewers.RANGE, frame, FxPriority.AMBIENT);
        return true;
    }

    private static boolean swing(Entity entity, InteractionHand hand) {
        if (!(entity instanceof LivingEntity living)) {
            return false;
        }
        Compat.swing(living, hand);
        return true;
    }

    private boolean armsRaised(Entity entity) {
        if (entity instanceof IronGolem || entity instanceof Ravager || entity instanceof Hoglin
            || entity instanceof Zoglin) {
            entity.level().broadcastEntityEvent(entity, ATTACK_EVENT);
            return true;
        }
        if (entity instanceof Mob mob && !mob.isAggressive()) {
            mob.setAggressive(true);
            later(ARMS_TICKS, () -> mob.setAggressive(false));
            return true;
        }
        return false;
    }

    private boolean offer(Entity entity) {
        if (!(entity instanceof IronGolem golem)) {
            return false;
        }
        golem.offerFlower(true);
        later(OFFER_TICKS, () -> golem.offerFlower(false));
        return true;
    }

    private boolean rear(Entity entity) {
        if (entity instanceof AbstractHorse horse) {
            horse.standIfPossible();
            return horse.isStanding();
        }
        if (entity instanceof PolarBear bear) {
            bear.setStanding(true);
            later(ARMS_TICKS, () -> bear.setStanding(false));
            return true;
        }
        return false;
    }

    private boolean crouch(Entity entity) {
        if (entity instanceof Fox fox) {
            fox.setIsCrouching(true);
            later(POSE_TICKS, () -> fox.setIsCrouching(false));
            return true;
        }
        if (entity.getPose() != Pose.STANDING || entity.isShiftKeyDown()) {
            return false;
        }
        entity.setShiftKeyDown(true);
        if (!(entity instanceof Player)) {
            entity.setPose(Pose.CROUCHING);
        }
        later(POSE_TICKS, () -> {
            entity.setShiftKeyDown(false);
            if (!(entity instanceof Player) && entity.getPose() == Pose.CROUCHING) {
                entity.setPose(Pose.STANDING);
            }
        });
        return true;
    }

    private static boolean shake(Entity entity) {
        if (!(entity instanceof Wolf)) {
            return false;
        }
        entity.level().broadcastEntityEvent(entity, SHAKE_EVENT);
        return true;
    }

    private static boolean hurt(Entity entity) {
        if (!(entity instanceof LivingEntity living)) {
            return false;
        }
        FidelityCompat.sendToTracking(living, new ClientboundHurtAnimationPacket(living));
        return true;
    }

    private boolean block(Entity entity) {
        if (!(entity instanceof LivingEntity living) || living.isUsingItem()) {
            return false;
        }
        InteractionHand hand = shieldHand(living);
        if (hand == null) {
            return false;
        }
        living.startUsingItem(hand);
        later(ARMS_TICKS, () -> {
            if (living.isUsingItem() && living.getUsedItemHand() == hand) {
                living.stopUsingItem();
            }
        });
        return true;
    }

    private static InteractionHand shieldHand(LivingEntity living) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = living.getItemInHand(hand);
            if (held.getItem() instanceof ShieldItem) {
                return hand;
            }
        }
        return null;
    }

    private void later(int ticks, Runnable action) {
        reverts.add(new Revert(tick + ticks, action));
    }

    private void tick(MinecraftServer server) {
        tick++;
        if (reverts.isEmpty()) {
            return;
        }
        for (Revert revert : new ArrayList<>(reverts)) {
            if (revert.at() <= tick) {
                reverts.remove(revert);
                revert.action().run();
            }
        }
    }
}
