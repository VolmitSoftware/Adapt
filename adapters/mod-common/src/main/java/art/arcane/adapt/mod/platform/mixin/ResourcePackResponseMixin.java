package art.arcane.adapt.mod.platform.mixin;

import art.arcane.adapt.mod.network.ModPackLink;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands resource pack reports to {@link ModPackLink} once vanilla moved them onto the server thread. */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ResourcePackResponseMixin {
    @Inject(method = "handleResourcePackResponse", at = @At("RETURN"))
    private void adapt$packResponse(ServerboundResourcePackPacket packet, CallbackInfo callback) {
        ServerCommonPacketListenerImpl self = (ServerCommonPacketListenerImpl) (Object) this;
        if (self instanceof ServerGamePacketListenerImpl game) {
            ModPackLink.LINK.played(game.player.getUUID(), packet);
        } else if (self instanceof ServerConfigurationPacketListenerImpl) {
            ModPackLink.LINK.configured(self.getOwner().id(), packet);
        }
    }
}
