package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.player.ClientStateClient;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Shows the vanilla anvil cost struck through beside the reduced one the server charges. */
@Mixin(AnvilScreen.class)
public abstract class AnvilCostEvents {
    @ModifyArg(method = "renderLabels(Lnet/minecraft/client/gui/GuiGraphics;II)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/chat/Component;translatable(Ljava/lang/String;[Ljava/lang/Object;)Lnet/minecraft/network/chat/MutableComponent;"),
            index = 1, require = 0)
    private Object[] adapt$cost(Object[] args) {
        if (args.length != 1) {
            return args;
        }
        Object shown = ClientStateClient.anvilCost(args[0]);
        return shown == args[0] ? args : new Object[]{shown};
    }
}
