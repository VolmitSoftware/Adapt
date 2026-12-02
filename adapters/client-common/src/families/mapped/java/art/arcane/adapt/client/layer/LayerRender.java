package art.arcane.adapt.client.layer;

import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.api.viewer.LayerLook;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * Draws {@link LayerClient} layers on living entities: shells on the entity's own model, carried items at body anchors
 * and count pips over the head. The model keeps its vanilla pose.
 */
public final class LayerRender {
    private static final ResourceLocation SWIRL = ResourceLocation.tryParse("minecraft:textures/entity/creeper/creeper_armor.png");
    private static final String PIP = "●";
    private static final float SHELL_GROWTH = 1.06F;
    private static final float ITEM_SCALE = 0.45F;
    private static final float DECAL = 0.18F;
    private static final float NAMEPLATE_LIFT = 0.8F;
    private static final int NAMEPLATE_BACKGROUND = 0x40000000;

    private LayerRender() {
    }

    /** Shells, drawn in model space before the renderer pops its pose. */
    public static void renderShells(LivingEntity entity, float partialTick, EntityModel<?> model, PoseStack pose,
                                    MultiBufferSource buffers, int light) {
        if (entity.isInvisible()) {
            return;
        }
        List<ClientLayer> layers = LayerClient.layers(entity.getId());
        if (layers.isEmpty()) {
            return;
        }
        float age = entity.tickCount + partialTick;
        float centre = 1.501F - (entity.getBbHeight() / Math.max(0.01F, entity.getScale())) * 0.5F;
        for (ClientLayer layer : layers) {
            LayerStyle look = LayerStyle.of(layer);
            if (look.shell() == LayerStyle.Shell.NONE) {
                continue;
            }
            RenderType type = look.shell() == LayerStyle.Shell.SWIRL
                    ? RenderType.energySwirl(SWIRL, (age * 0.01F) % 1.0F, (age * 0.01F) % 1.0F)
                    : RenderType.entityTranslucent(ResourceLocation.tryParse(look.texture()));
            int color = look.shell() == LayerStyle.Shell.SWIRL ? dim(look.color()) : look.color();
            pose.pushPose();
            pose.translate(0.0F, centre, 0.0F);
            pose.scale(SHELL_GROWTH, SHELL_GROWTH, SHELL_GROWTH);
            pose.translate(0.0F, -centre, 0.0F);
            ModelPaint.paint(model, pose, buffers.getBuffer(type), light, color);
            pose.popPose();
        }
    }

    /** Carried items and pips, drawn at the entity's feet after the model. */
    public static void renderAttached(LivingEntity entity, float partialTick, PoseStack pose, MultiBufferSource buffers,
                                      int light) {
        if (entity.isInvisible()) {
            return;
        }
        List<ClientLayer> layers = LayerClient.layers(entity.getId());
        Component nameplate = NameplateClient.text(entity.getId());
        if (layers.isEmpty() && nameplate == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        float height = entity.getBbHeight();
        float half = entity.getBbWidth() * 0.5F;
        float bodyRot = entity.yBodyRotO + (entity.yBodyRot - entity.yBodyRotO) * partialTick;
        float age = entity.tickCount + partialTick;
        int pipRow = 0;
        for (ClientLayer layer : layers) {
            LayerStyle look = LayerStyle.of(layer);
            ItemStack stack = look.carries() ? stack(layer) : ItemStack.EMPTY;
            if (!stack.isEmpty()) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyRot));
                anchor(pose, look.anchor(), height, half, entity.getEyeHeight(), age);
                pose.scale(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE);
                minecraft.getItemRenderer().renderStatic(entity, stack, ItemDisplayContext.FIXED, false, pose, buffers,
                        entity.level(), light, OverlayTexture.NO_OVERLAY, entity.getId());
                pose.popPose();
            }
            if (look.decal() != null) {
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyRot));
                anchor(pose, look.anchor(), height, half, entity.getEyeHeight(), age);
                Decal.draw(pose, buffers.getBuffer(RenderType.entityTranslucent(ResourceLocation.tryParse(look.decal()))),
                        light, DECAL);
                pose.popPose();
            }
            int pips = look.pipCount(layer.value());
            if (pips > 0) {
                Font font = minecraft.font;
                String text = PIP.repeat(pips);
                pose.pushPose();
                pose.translate(0.0F, height + 0.35F + pipRow * 0.18F, 0.0F);
                pose.mulPose(minecraft.getEntityRenderDispatcher().cameraOrientation());
                pose.scale(-0.025F, -0.025F, 0.025F);
                font.drawInBatch(text, -font.width(text) / 2.0F, 0.0F, 0xFF000000 | look.color(), false,
                        pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, light);
                pose.popPose();
                pipRow++;
            }
        }
        if (nameplate != null) {
            Font font = minecraft.font;
            pose.pushPose();
            pose.translate(0.0F, height + NAMEPLATE_LIFT + pipRow * 0.18F, 0.0F);
            pose.mulPose(minecraft.getEntityRenderDispatcher().cameraOrientation());
            pose.scale(-0.025F, -0.025F, 0.025F);
            font.drawInBatch(nameplate, -font.width(nameplate) / 2.0F, 0.0F, 0xFFFFFFFF, false, pose.last().pose(),
                    buffers, Font.DisplayMode.NORMAL, NAMEPLATE_BACKGROUND, light);
            pose.popPose();
        }
    }

    private static void anchor(PoseStack pose, LayerLook.Anchor anchor, float height, float half, float eye,
                               float age) {
        switch (anchor) {
            case HEAD -> pose.translate(0.0F, height + 0.12F, 0.0F);
            case MOUTH -> pose.translate(0.0F, eye - 0.12F, -(half + 0.12F));
            case BACK -> {
                pose.translate(0.0F, height * 0.62F, half + 0.06F);
                pose.mulPose(Axis.YP.rotationDegrees(180.0F));
            }
            case CHEST -> pose.translate(0.0F, height * 0.5F, -(half + 0.22F));
            case BODY -> pose.translate(0.0F, height * 0.55F, -(half + 0.02F));
            case FEET -> pose.translate(0.0F, 0.08F, -(half * 0.4F));
            case OFF_HAND -> pose.translate(-(half + 0.08F), height * 0.42F, -0.12F);
            case ABOVE -> {
                pose.translate(0.0F, height + 0.45F + (float) Math.sin(age * 0.1F) * 0.05F, 0.0F);
                pose.mulPose(Axis.YP.rotationDegrees(age * 3.0F));
            }
            default -> pose.translate(half + 0.08F, height * 0.42F, -0.12F);
        }
    }

    private static ItemStack stack(ClientLayer layer) {
        if (layer.item() == null) {
            return ItemStack.EMPTY;
        }
        Optional<Item> item = BuiltInRegistries.ITEM.getOptional(ModConversions.identifier(layer.item()));
        return item.map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private static int dim(int color) {
        int alpha = (color >>> 24) & 0xFF;
        int red = ((color >> 16) & 0xFF) * alpha / 255 / 2;
        int green = ((color >> 8) & 0xFF) * alpha / 255 / 2;
        int blue = (color & 0xFF) * alpha / 255 / 2;
        return 0xFF000000 | (red << 16) | (green << 8) | blue;
    }
}
