package art.arcane.adapt.client.layer;

import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.platform.value.Id;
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
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.EnumMap;
import java.util.List;
import java.util.Optional;

/**
 * Draws {@link LayerClient} layers on living entities: shells on the entity's own model, carried items at body anchors,
 * inset cards flush on body faces and one row of count pips over the head. The model keeps its vanilla pose.
 */
public final class LayerRender {
    private static final String PIP = "•";
    private static final float SHELL_GROWTH = 1.06F;
    private static final float ITEM_SCALE = 0.45F;
    private static final float PIP_ROW = 0.18F;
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
        float centre = 1.501F - (entity.getBbHeight() / Math.max(0.01F, entity.getScale())) * 0.5F;
        for (ClientLayer layer : layers) {
            LayerStyle look = LayerStyle.of(layer);
            if (look.shell() == LayerStyle.Shell.NONE) {
                continue;
            }
            RenderType type = RenderType.entityTranslucent(ResourceLocation.tryParse(look.texture(entity.getMainArm() == HumanoidArm.LEFT)));
            pose.pushPose();
            pose.translate(0.0F, centre, 0.0F);
            pose.scale(SHELL_GROWTH, SHELL_GROWTH, SHELL_GROWTH);
            pose.translate(0.0F, -centre, 0.0F);
            ModelPaint.paint(model, pose, buffers.getBuffer(type), light, look.color());
            pose.popPose();
        }
    }

    /** Carried items, insets and the pip row, drawn at the entity's feet after the model. */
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
        EnumMap<LayerLook.Anchor, Integer> insets = new EnumMap<>(LayerLook.Anchor.class);
        for (ClientLayer layer : layers) {
            LayerStyle look = LayerStyle.of(layer);
            ItemStack stack = stack(look.item());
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
                int depth = insets.getOrDefault(look.anchor(), 0);
                insets.put(look.anchor(), depth + 1);
                InsetPlacement at = InsetPlacement.of(look.anchor(), height, half, depth);
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyRot));
                pose.translate(0.0F, at.y(), at.z());
                if (at.back()) {
                    pose.mulPose(Axis.YP.rotationDegrees(180.0F));
                }
                Decal.draw(pose, buffers.getBuffer(RenderType.entityTranslucent(ResourceLocation.tryParse(look.decal()))),
                        light, at.halfSize(), look.color());
                pose.popPose();
            }
        }
        List<LayerStyle.PipRun> runs = LayerStyle.pipRow(layers);
        if (!runs.isEmpty()) {
            Font font = minecraft.font;
            MutableComponent row = Component.empty();
            for (LayerStyle.PipRun run : runs) {
                row.append(Component.literal(PIP.repeat(run.count()))
                        .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(run.color() & 0xFFFFFF))));
            }
            pose.pushPose();
            pose.translate(0.0F, height + 0.35F, 0.0F);
            pose.mulPose(minecraft.getEntityRenderDispatcher().cameraOrientation());
            pose.scale(-0.025F, -0.025F, 0.025F);
            font.drawInBatch(row, -font.width(row) / 2.0F, 0.0F, 0xFFFFFFFF, false, pose.last().pose(), buffers,
                    Font.DisplayMode.NORMAL, 0, light);
            pose.popPose();
        }
        if (nameplate != null) {
            Font font = minecraft.font;
            pose.pushPose();
            pose.translate(0.0F, height + NAMEPLATE_LIFT + (runs.isEmpty() ? 0.0F : PIP_ROW), 0.0F);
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

    private static ItemStack stack(Id id) {
        if (id == null) {
            return ItemStack.EMPTY;
        }
        Optional<Item> item = BuiltInRegistries.ITEM.getOptional(ModConversions.identifier(id));
        return item.map(ItemStack::new).orElse(ItemStack.EMPTY);
    }
}
