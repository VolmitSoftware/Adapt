package art.arcane.adapt.client.entity;

import art.arcane.adapt.mod.registry.entity.AdaptDecoy;
import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

/** Draws a decoy as its owner: a stand-in player with the owner's skin, drawn by the vanilla player renderer. */
public final class DecoyRenderer<T extends AdaptEntity> extends EntityRenderer<T> {
    private final EntityRenderDispatcher dispatcher;

    public DecoyRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.dispatcher = context.getEntityRenderDispatcher();
    }

    @Override
    public ResourceLocation getTextureLocation(T entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public void render(T entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (entity instanceof AdaptDecoy decoy) {
            RemotePlayer stand = DecoyStandIns.of(decoy);
            if (stand != null) {
                dispatcher.render(stand, 0.0D, 0.0D, 0.0D, yaw, partialTick, pose, buffers, light);
            }
        }
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }
}
