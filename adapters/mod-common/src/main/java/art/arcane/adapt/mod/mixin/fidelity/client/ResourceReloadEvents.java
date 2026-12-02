package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.fx.FxClient;
import net.minecraft.client.resources.language.LanguageManager;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drops cached palettes, sprites and cues on every client resource reload, on every loader. */
@Mixin(LanguageManager.class)
public abstract class ResourceReloadEvents {
    @Inject(method = "onResourceManagerReload", at = @At("TAIL"))
    private void adapt$reloadFx(ResourceManager resources, CallbackInfo callback) {
        FxClient.reload();
    }
}
