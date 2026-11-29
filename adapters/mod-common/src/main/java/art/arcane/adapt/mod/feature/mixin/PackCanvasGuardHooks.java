package art.arcane.adapt.mod.feature.mixin;

import art.arcane.adapt.mod.feature.menu.PackCanvasMenu;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class PackCanvasGuardHooks {
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V", at = @At("HEAD"), cancellable = true)
    private void adapt$guardPackCanvas(Packet<?> packet, ChannelFutureListener listener, CallbackInfo callback) {
        Object self = this;
        if (self instanceof ServerGamePacketListenerImpl game && PackCanvasMenu.hides(game.player, packet)) {
            callback.cancel();
        }
    }
}
