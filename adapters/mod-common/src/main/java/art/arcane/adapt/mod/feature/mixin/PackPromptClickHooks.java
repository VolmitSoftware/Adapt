package art.arcane.adapt.mod.feature.mixin;

import art.arcane.adapt.mod.feature.menu.ModPackPrompts;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class PackPromptClickHooks {
    @Inject(method = "handleCustomClickAction(Lnet/minecraft/network/protocol/common/ServerboundCustomClickActionPacket;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER),
            cancellable = true)
    private void adapt$answerPackPrompt(ServerboundCustomClickActionPacket packet, CallbackInfo callback) {
        Object self = this;
        if (self instanceof ServerGamePacketListenerImpl game && ModPackPrompts.clicked(game.player, packet.id(), packet.payload())) {
            callback.cancel();
        }
    }
}
