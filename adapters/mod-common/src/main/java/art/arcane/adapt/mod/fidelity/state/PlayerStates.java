package art.arcane.adapt.mod.fidelity.state;

import art.arcane.adapt.mod.mixin.fidelity.AttackStrengthAccess;
import art.arcane.adapt.mod.mixin.fidelity.EffectDurationAccess;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/** What the player windows change in vanilla player ticks, on whichever side the player lives. */
public final class PlayerStates {
    private PlayerStates() {
    }

    public static PlayerWindows table(Entity entity) {
        return PlayerWindows.side(!(entity instanceof ServerPlayer));
    }

    /** Extra use countdown steps this tick for {@code entity} using {@code stack}; 0 without a use-time window. */
    public static int useSteps(LivingEntity entity, ItemStack stack) {
        if (!(entity instanceof Player) || stack.isEmpty()) {
            return 0;
        }
        PlayerWindows table = table(entity);
        UUID uuid = entity.getUUID();
        Id item = ModConversions.id(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        PlayerWindows.Window window = table.get(uuid, ClientStates.useKind(item), entity.tickCount);
        if (window == null) {
            window = table.get(uuid, ClientStates.USE_TIME, entity.tickCount);
        }
        return window == null ? 0 : window.extraSteps();
    }

    /** The remaining use ticks after {@code steps} extra steps, never finishing the use early on its own. */
    public static int remaining(int remaining, int steps) {
        if (steps > 0) {
            return Math.max(Math.min(remaining, 1), remaining - steps);
        }
        return remaining - steps;
    }

    /** A swing duration under the player's swing speed window, or on a client under any entity's. */
    public static int swingDuration(LivingEntity entity, int duration) {
        if (!(entity instanceof Player) && !entity.level().isClientSide()) {
            return duration;
        }
        double factor = table(entity).factor(entity.getUUID(), ClientStates.SWING_SPEED, entity.tickCount);
        return factor == 1.0D ? duration : Math.max(1, (int) Math.round(duration / factor));
    }

    /** The attack cooldown under the player's swing speed window. */
    public static float attackDelay(Player player, float delay) {
        double factor = table(player).factor(player.getUUID(), ClientStates.SWING_SPEED, player.tickCount);
        return factor == 1.0D ? delay : (float) Math.max(1.0D, delay / factor);
    }

    /** Whether {@code player}'s attacks swing the off hand now. */
    public static boolean offhandAttacks(Player player) {
        return table(player).active(player.getUUID(), ClientStates.OFFHAND_ATTACKS, player.tickCount);
    }

    /** Fills the attack charge to {@code charge}, 0 to 1. */
    public static void attackCharge(Player player, float charge) {
        float clamped = Float.isFinite(charge) ? Math.max(0.0F, Math.min(1.0F, charge)) : 0.0F;
        ((AttackStrengthAccess) player).adapt$setAttackStrengthTicker(
            Math.round(clamped * player.getCurrentItemAttackStrengthDelay()));
    }

    /** Gives back the tick every timed effect of {@code entity} just lost, while its freeze window is open. */
    public static void holdEffects(LivingEntity entity) {
        if (!table(entity).active(entity.getUUID(), ClientStates.FREEZE_EFFECTS, entity.tickCount)) {
            return;
        }
        for (MobEffectInstance effect : entity.getActiveEffects()) {
            if (!effect.isInfiniteDuration() && effect.getDuration() > 0) {
                ((EffectDurationAccess) effect).adapt$setDuration(effect.getDuration() + 1);
            }
        }
    }
}
