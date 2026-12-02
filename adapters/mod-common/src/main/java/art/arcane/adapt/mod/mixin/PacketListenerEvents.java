package art.arcane.adapt.mod.mixin;

import art.arcane.adapt.mod.event.InteractHooks;
import art.arcane.adapt.mod.event.InventoryHooks;
import art.arcane.adapt.mod.event.MoveState;
import art.arcane.adapt.mod.event.PlayerHooks;
import art.arcane.adapt.platform.entity.TeleportCause;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundTeleportToEntityPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Player input from the network. Every hook sits after vanilla re-scheduled the packet onto the
 * server thread, so it never runs on a network thread.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PacketListenerEvents implements MoveState.Holder {
    @Shadow
    public ServerPlayer player;

    @Unique
    private final MoveState adapt$moveState = new MoveState();

    @Shadow
    public abstract boolean hasClientLoaded();

    @Override
    public MoveState adapt$moveState() {
        return adapt$moveState;
    }

    @Inject(method = "handlePlayerInput", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;setShiftKeyDown(Z)V"))
    private void adapt$sneaking(ServerboundPlayerInputPacket packet, CallbackInfo callback) {
        if (PlayerHooks.sneaking(player, packet.input().shift())) {
            callback.cancel();
        }
    }

    @Inject(method = "handlePlayerCommand", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;setSprinting(Z)V"))
    private void adapt$sprinting(ServerboundPlayerCommandPacket packet, CallbackInfo callback) {
        if (PlayerHooks.sprinting(player, packet.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING)) {
            callback.cancel();
        }
    }

    @Inject(method = "handlePlayerAbilities", cancellable = true, at = @At(value = "FIELD",
        target = "Lnet/minecraft/world/entity/player/Abilities;flying:Z", opcode = org.objectweb.asm.Opcodes.PUTFIELD))
    private void adapt$flying(ServerboundPlayerAbilitiesPacket packet, CallbackInfo callback) {
        if (PlayerHooks.flying(player, packet.isFlying())) {
            callback.cancel();
        }
    }

    @Inject(method = "handleSetCarriedItem", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/player/Inventory;getSelectedSlot()I", ordinal = 0))
    private void adapt$holding(ServerboundSetCarriedItemPacket packet, CallbackInfo callback) {
        if (PlayerHooks.holding(player, packet.getSlot())) {
            callback.cancel();
        }
    }

    @Inject(method = "handlePlayerAction", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread", shift = At.Shift.AFTER))
    private void adapt$swapping(ServerboundPlayerActionPacket packet, CallbackInfo callback) {
        if (packet.getAction() == ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND && hasClientLoaded()
            && PlayerHooks.swapping(player)) {
            callback.cancel();
        }
    }

    @Inject(method = "handleUseItem", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayerGameMode;useItem(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;"))
    private void adapt$rightClickAir(ServerboundUseItemPacket packet, CallbackInfo callback, @Local InteractionHand hand) {
        if (InteractHooks.rightClickAir(player, hand)) {
            callback.cancel();
        }
    }

    @Inject(method = "handleInteract", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;interactOn(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/InteractionResult;"))
    private void adapt$interactingEntity(ServerboundInteractPacket packet, CallbackInfo callback) {
        if (InteractHooks.interactingEntity(player, player.level().getEntityOrPart(packet.entityId()), packet.hand(), packet.location())) {
            callback.cancel();
        }
    }

    @Inject(method = "handleContainerClick", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;suppressRemoteUpdates()V"))
    private void adapt$clicking(ServerboundContainerClickPacket packet, CallbackInfo callback) {
        if (InventoryHooks.clicking(player, packet.slotNum(), packet.buttonNum(), packet.containerInput().name())) {
            callback.cancel();
        }
    }

    @Inject(method = "handleContainerClick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;clicked(IILnet/minecraft/world/inventory/ContainerInput;Lnet/minecraft/world/entity/player/Player;)V",
        shift = At.Shift.AFTER))
    private void adapt$clicked(ServerboundContainerClickPacket packet, CallbackInfo callback) {
        InventoryHooks.clicked(player);
    }

    @Inject(method = {"handleMovePlayer", "handlePlayerPositionChange"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;isPassenger()Z", ordinal = 0))
    private void adapt$movePrepared(CallbackInfo callback) {
        PlayerHooks.movePrepared((ServerGamePacketListenerImpl) (Object) this, player, adapt$moveState);
    }

    /** Vanilla's server-side jump detection; the event itself waits for the accepted move below. */
    @Inject(method = {"handleMovePlayer", "handlePlayerPositionChange"}, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;jumpFromGround()V"))
    private void adapt$jumping(CallbackInfo callback) {
        PlayerHooks.jumping(player, adapt$moveState);
    }

    /**
     * The accepted-move branch, once vanilla placed the player where the packet says and took the client's ground
     * state, so handlers see a landing on the move that lands as Paper's collision does.
     */
    @Inject(method = {"handleMovePlayer", "handlePlayerPositionChange"}, cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;setOnGroundWithMovement(ZZLnet/minecraft/world/phys/Vec3;)V", shift = At.Shift.AFTER))
    private void adapt$moved(CallbackInfo callback) {
        if (PlayerHooks.moved((ServerGamePacketListenerImpl) (Object) this, player, adapt$moveState)) {
            callback.cancel();
        }
    }

    /** Arm swing (26.1.2 and 26.2) or punch (26.3) packets. */
    @Inject(method = {"handleAnimate", "handlePunch"}, cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;swing"))
    private void adapt$swung(CallbackInfo callback) {
        InteractHooks.swung(player);
        if (art.arcane.adapt.mod.event.player.PlayerGapHooks.animating(player)) {
            callback.cancel();
        }
    }

    /**
     * A spear jab: the server swings the arm itself, with no swing packet from the client. Cancelling the swing event
     * leaves the jab and its damage alone.
     */
    @Inject(method = "handlePlayerAction", require = 0, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/component/PiercingWeapon;attack"))
    private void adapt$jabbed(CallbackInfo callback) {
        art.arcane.adapt.mod.event.player.PlayerGapHooks.animating(player);
    }

    @Inject(method = "handleTeleportToEntityPacket", at = @At("HEAD"))
    private void adapt$spectating(ServerboundTeleportToEntityPacket packet, CallbackInfo callback) {
        PlayerHooks.teleportCause(TeleportCause.SPECTATE);
    }

    @Inject(method = "handleTeleportToEntityPacket", at = @At("RETURN"))
    private void adapt$spectated(ServerboundTeleportToEntityPacket packet, CallbackInfo callback) {
        PlayerHooks.teleportCauseEnd();
    }
}
