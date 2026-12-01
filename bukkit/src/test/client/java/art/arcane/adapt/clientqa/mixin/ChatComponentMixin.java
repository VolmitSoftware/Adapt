package art.arcane.adapt.clientqa.mixin;

import art.arcane.adapt.clientqa.ClientBridge;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Inject(method = "addServerSystemMessage", at = @At("HEAD"))
    private void serverLine(Component message, CallbackInfo callback) {
        ClientBridge.chat(message);
    }

    @Inject(method = "addPlayerMessage", at = @At("HEAD"))
    private void playerLine(Component message, MessageSignature signature, GuiMessageTag tag, CallbackInfo callback) {
        ClientBridge.chat(message);
    }
}
