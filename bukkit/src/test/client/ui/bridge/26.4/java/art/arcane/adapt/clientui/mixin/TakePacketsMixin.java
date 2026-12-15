package art.arcane.adapt.clientui.mixin;

import art.arcane.adapt.clientui.TakeEvidence;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class TakePacketsMixin {
    @Inject(method = "handleAddEntity", at = @At("RETURN"))
    private void adaptUiSpawn(ClientboundAddEntityPacket packet, CallbackInfo callback) {
        if (TakeEvidence.active()) {
            String type = BuiltInRegistries.ENTITY_TYPE.getKey(packet.getType()).toString();
            TakeEvidence.add("spawn", type, packet.getId());
            if ("minecraft:arrow".equals(type)) {
                TakeEvidence.add("velocity", "arrow", packet.getMovement().length());
            }
        }
    }

    @Inject(method = "handleBlockUpdate", at = @At("RETURN"))
    private void adaptUiBlock(ClientboundBlockUpdatePacket packet, CallbackInfo callback) {
        if (TakeEvidence.active()) {
            TakeEvidence.add("block", BuiltInRegistries.BLOCK.getKey(packet.getBlockState().getBlock()).toString(),
                    packet.getPos().asLong());
        }
    }

    @Inject(method = "handleChunkBlocksUpdate", at = @At("RETURN"))
    private void adaptUiBlocks(ClientboundSectionBlocksUpdatePacket packet, CallbackInfo callback) {
        if (TakeEvidence.active()) {
            packet.runUpdates((pos, state) ->
                    TakeEvidence.add("block", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), pos.asLong()));
        }
    }

    @Inject(method = "handleSystemChat", at = @At("RETURN"))
    private void adaptUiChat(ClientboundSystemChatPacket packet, CallbackInfo callback) {
        if (TakeEvidence.active() && !packet.overlay()) {
            TakeEvidence.add("chat", packet.content().getString(), 1);
        }
    }
}
