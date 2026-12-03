package art.arcane.adapt.client.entity;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws thrown items, thrown blocks, bolts and hooks: a spinning item tumbles end over end edge-on along its flight,
 * other items face the camera, and a shown block turns in place.
 * A bolt with no shown item draws an arrow and a hook a tripwire hook; a homing bolt draws nothing here, its streak
 * is a world line.
 */
public final class StyleRenderer<T extends AdaptEntity> extends EntityRenderer<T> {
    public StyleRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(T entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }

    @Override
    public void render(T entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft minecraft = Minecraft.getInstance();
        BlockState block = entity.shownBlock();
        Tumble.Track track = entity.kind() == EntityKind.BOLT || entity.kind() == EntityKind.HOOK ? null : Tumble.track(entity, partialTick);
        boolean spins = track != null && track.spins();
        float spin = spins ? track.spin() : 0.0F;
        if (!block.isAir() && block.getRenderShape() != RenderShape.INVISIBLE) {
            pose.pushPose();
            pose.translate(0.0D, 0.5D, 0.0D);
            pose.mulPose(Axis.XP.rotationDegrees(spin));
            pose.translate(-0.5D, -0.5D, -0.5D);
            minecraft.getBlockRenderer().renderSingleBlock(block, pose, buffers, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        } else {
            ItemStack shown = shown(entity);
            if (!shown.isEmpty()) {
                pose.pushPose();
                if (spins) {
                    Tumble.apply(pose, track.heading(Tumble.restingHeading(entity)), spin, entity.getBbHeight() * 0.5F);
                } else {
                    pose.mulPose(entityRenderDispatcher.cameraOrientation());
                }
                minecraft.getItemRenderer().renderStatic(shown, spins ? ItemDisplayContext.NONE : ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY, pose, buffers,
                        entity.level(), entity.getId());
                pose.popPose();
            }
        }
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    private static ItemStack shown(AdaptEntity entity) {
        if (entity.kind() == EntityKind.BOLT && entity.link() >= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack shown = entity.shownItem();
        if (!shown.isEmpty()) {
            return shown;
        }
        if (entity.kind() == EntityKind.BOLT) {
            return new ItemStack(Items.ARROW);
        }
        return entity.kind() == EntityKind.HOOK ? new ItemStack(Items.TRIPWIRE_HOOK) : ItemStack.EMPTY;
    }
}
