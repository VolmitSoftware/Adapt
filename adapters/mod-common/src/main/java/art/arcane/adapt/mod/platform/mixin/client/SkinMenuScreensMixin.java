package art.arcane.adapt.mod.platform.mixin.client;

import art.arcane.adapt.client.skin.SkinScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opens a server-skinned chest as Adapt's skinned screen instead of vanilla's; the container type stays vanilla. */
@Mixin(MenuScreens.class)
public abstract class SkinMenuScreensMixin {
    @Inject(method = "create(Lnet/minecraft/world/inventory/MenuType;Lnet/minecraft/client/Minecraft;ILnet/minecraft/network/chat/Component;)V",
            at = @At("HEAD"), cancellable = true)
    private static void adapt$openSkinned(MenuType<?> type, Minecraft minecraft, int containerId, Component title, CallbackInfo callback) {
        if (type != null && SkinScreens.open(type, minecraft, containerId, title)) {
            callback.cancel();
        }
    }
}
