package art.arcane.adapt.client.assets;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** {@link AssetTextures} over the client's resource manager and texture manager. */
public final class MinecraftAssetTextures implements AssetTextures {
    // An external provider leaves its GPU texture to the caller, so each upload is closed here once it is replaced or released.
    private final Map<Identifier, TextureResources> uploads = new HashMap<>();

    @Override
    public boolean local(String id) {
        Identifier location = Identifier.tryParse(id);
        return location != null && Minecraft.getInstance().getResourceManager().getResource(location).isPresent();
    }

    @Override
    public boolean register(String id, byte[] png) {
        Identifier location = Identifier.tryParse(id);
        if (location == null) {
            return false;
        }
        try (NativeImage image = NativeImage.read(png)) {
            TextureResources upload = TextureResources.from2dImage(location::toString, image);
            Minecraft.getInstance().getTextureManager().registerProvider(location, new ExternalTextureProvider(upload));
            TextureResources replaced = uploads.put(location, upload);
            if (replaced != null) {
                replaced.close();
            }
            return true;
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
    }

    @Override
    public void release(String id) {
        Identifier location = Identifier.tryParse(id);
        if (location != null) {
            Minecraft.getInstance().getTextureManager().release(location);
            TextureResources upload = uploads.remove(location);
            if (upload != null) {
                upload.close();
            }
        }
    }
}
