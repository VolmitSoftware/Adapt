package art.arcane.adapt.fabric.client.mixin;

import art.arcane.adapt.client.art.MinecraftArtPack;
import art.arcane.adapt.client.items.look.MinecraftItemLookPack;
import net.minecraft.client.resources.ClientPackSource;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.RepositorySource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.LinkedHashSet;
import java.util.Set;

/** Adds the item look and art override packs to the client's resource pack repository, the one built over {@link ClientPackSource}. */
@Mixin(PackRepository.class)
public abstract class PackRepositoryItemLookMixin {
    @Shadow
    @Final
    @Mutable
    private Set<RepositorySource> sources;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void adapt$addItemLooks(RepositorySource[] given, CallbackInfo callback) {
        for (RepositorySource source : given) {
            if (source instanceof ClientPackSource) {
                Set<RepositorySource> all = new LinkedHashSet<>(sources);
                all.add(MinecraftItemLookPack.SOURCE);
                all.add(MinecraftArtPack.SOURCE);
                sources = all;
                return;
            }
        }
    }
}
